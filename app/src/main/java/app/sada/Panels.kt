package app.sada

import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.PresetReverb
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun Options(names: List<String>, selected: Int, action: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        names.forEachIndexed { i, name ->
            FilterChip(
                selected = selected == i,
                onClick = { action(i) },
                label = { Text(name) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Shelf(model: PlayerModel, s: Screen, onSelect: () -> Unit) {
    val ctx = LocalContext.current
    val isArabic = LocalIsArabic.current
    var data by remember { mutableStateOf<List<Song>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    LaunchedEffect(refresh) { data = ctx.catalog() }

    var search by remember { mutableStateOf("") }
    var category by remember { mutableIntStateOf(0) } // 0=All,1=Audio,2=Video,3=Fav,4=Folders,5=Playlists
    var sortMode by remember { mutableIntStateOf(0) } // 0=Newest,1=Name,2=Duration,3=Size
    var sortMenu by remember { mutableStateOf(false) }
    var activeFolder by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var addToPlaylistSong by remember { mutableStateOf<Song?>(null) }
    var inspectPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var inspectTracks by remember { mutableStateOf<List<PlaylistTrack>>(emptyList()) }

    val prefs = remember { ctx.getSharedPreferences("stars", Context.MODE_PRIVATE) }
    var stars by remember { mutableStateOf(prefs.all.keys.toSet()) }

    val filtered = remember(data, search, category, stars, sortMode, activeFolder) {
        val base = data.orEmpty().filter {
            (search.isBlank() || it.title.contains(search, true) || it.folder.contains(search, true) || it.artist.contains(search, true)) &&
                when (category) {
                    1 -> !it.video
                    2 -> it.video
                    3 -> it.uri.toString() in stars
                    4 -> activeFolder == null || it.folder == activeFolder
                    else -> true
                }
        }
        when (sortMode) {
            1 -> base.sortedBy { it.title.lowercase(Locale.getDefault()) }
            2 -> base.sortedByDescending { it.durationMs }
            3 -> base.sortedByDescending { it.sizeBytes }
            else -> base.sortedByDescending { it.date }
        }
    }

    val folders = remember(data, search) {
        data.orEmpty()
            .filter { search.isBlank() || it.folder.contains(search, true) || it.title.contains(search, true) }
            .groupBy { it.folder.ifBlank { "/" } }
            .entries
            .sortedByDescending { it.value.size }
    }

    LaunchedEffect(inspectPlaylist, s.playlists) {
        inspectTracks = inspectPlaylist?.let { model.getPlaylistTracks(it.id) }.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Search Bar
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(onClick = { search = "" }) {
                        Icon(Icons.Rounded.Close, txt("مسح البحث", "Clear"))
                    }
                }
            },
            placeholder = { Text(txt("ابحث بالاسم أو المجلد أو القارئ...", "Search file, folder, or artist...")) },
            singleLine = true
        )

        // Categories
        Options(
            names = listOf(
                txt("الكل", "All"),
                txt("الصوت", "Audio"),
                txt("الفيديو", "Video"),
                txt("المفضلة", "Favorites"),
                txt("المجلدات", "Folders"),
                txt("قوائمي", "Playlists")
            ),
            selected = category
        ) {
            category = it
            if (it != 4) activeFolder = null
        }

        // Action Bar (Scan + Sort + Play All)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FilledTonalButton(
                onClick = {
                    val names = if (Build.VERSION.SDK_INT >= 33) {
                        arrayOf("android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VIDEO")
                    } else {
                        arrayOf("android.permission.READ_EXTERNAL_STORAGE")
                    }
                    if (names.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                        refresh++
                    } else {
                        permissions.launch(names)
                    }
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(txt("فحص الوسائط", "Scan media"))
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (category == 5) {
                    Button(
                        onClick = { showCreatePlaylist = true },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(txt("قائمة جديدة", "New playlist"))
                    }
                } else {
                    if (filtered.isNotEmpty() && (category != 4 || activeFolder != null)) {
                        TextButton(onClick = {
                            model.loadSongs(filtered, 0)
                            onSelect()
                        }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(txt("تشغيل الكل", "Play all"))
                        }
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, txt("ترتيب", "Sort"))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(
                                txt("الأحدث", "Newest"),
                                txt("الاسم", "Name"),
                                txt("المدة", "Duration"),
                                txt("الحجم", "Size")
                            ).forEachIndexed { idx, label ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    trailingIcon = {
                                        if (sortMode == idx) Icon(Icons.Rounded.Check, null)
                                    },
                                    onClick = {
                                        sortMode = idx
                                        sortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (category == 4 && activeFolder != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { activeFolder = null }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, txt("عودة للمجلدات", "Back to folders"), Modifier.size(18.dp))
                }
                Text(
                    activeFolder.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        when {
            category == 5 -> {
                if (s.playlists.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.LibraryMusic,
                        title = txt("لا توجد قوائم تشغيل بعد", "No playlists yet"),
                        subtitle = txt("أنشئ قوائم مخصصة للقرآن، البودكاست، أو مقاطعك المفضلة لتشغيلها بضغطة واحدة.", "Create custom playlists for podcasts, recitations, or music."),
                        primaryLabel = txt("إنشاء قائمة تشغيل", "Create playlist"),
                        onPrimaryClick = { showCreatePlaylist = true }
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(s.playlists, key = { it.playlist.id }) { summary ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { inspectPlaylist = summary.playlist }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(46.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(summary.playlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            txt("${summary.trackCount} مقطع", "${summary.trackCount} tracks"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalIconButton(
                                        enabled = summary.trackCount > 0,
                                        onClick = { model.playPlaylist(summary.playlist.id, onSelect) }
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, txt("تشغيل القائمة", "Play playlist"))
                                    }
                                    IconButton(onClick = { model.deletePlaylist(summary.playlist.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, txt("حذف", "Delete"))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            data == null -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            category == 4 && activeFolder == null -> {
                if (folders.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.FolderOpen,
                        title = txt("لا توجد مجلدات وسائط", "No media folders"),
                        subtitle = txt("اضغط «فحص الوسائط» لاكتشاف ملفات الصوت والفيديو على جهازك.", "Tap Scan media to discover device audio and video.")
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(folders, key = { it.key }) { (folderName, songsInFolder) ->
                            val totalMs = songsInFolder.sumOf { it.durationMs }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeFolder = folderName }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.size(46.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            folderName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val info = buildList {
                                            add(txt("${songsInFolder.size} ملف", "${songsInFolder.size} files"))
                                            if (totalMs > 0) add(SadaFormat.clock(totalMs))
                                        }.joinToString(" • ")
                                        Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    FilledTonalIconButton(onClick = {
                                        model.loadSongs(songsInFolder, 0)
                                        onSelect()
                                    }) {
                                        Icon(Icons.Rounded.PlayArrow, txt("تشغيل المجلد", "Play folder"))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            filtered.isEmpty() -> {
                EmptyStateView(
                    icon = Icons.Rounded.LibraryMusic,
                    title = txt("لا توجد ملفات مطابقة", "No matching files"),
                    subtitle = txt("جرّب البحث باسم آخر، أو اضغط «فحص الوسائط» لاكتشاف ملفات الجهاز.", "Try another keyword or tap Scan media.")
                )
            }

            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(filtered, key = { _, song -> song.uri.toString() }) { idx, song ->
                        val key = song.uri.toString()
                        val isStarred = key in stars
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    model.loadSongs(filtered, idx)
                                    onSelect()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (song.video) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (song.video) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                                            contentDescription = null,
                                            tint = if (song.video) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildList {
                                        if (song.artist.isNotBlank()) add(song.artist)
                                        if (song.folder.isNotBlank()) add(song.folder.substringAfterLast('/'))
                                        if (song.durationMs > 0) add(SadaFormat.clock(song.durationMs))
                                        if (song.sizeBytes > 0) add(SadaFormat.fileSize(song.sizeBytes, isArabic))
                                    }.joinToString(" • ")
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { model.appendSong(song) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.AddToQueue, txt("إضافة للقائمة الحالية", "Add to queue"), Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { addToPlaylistSong = song },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, txt("إضافة لقائمة تشغيل", "Add to playlist"), Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (isStarred) {
                                            prefs.edit().remove(key).apply()
                                            stars = stars - key
                                        } else {
                                            prefs.edit().putBoolean(key, true).apply()
                                            stars = stars + key
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = txt("مفضلة", "Favorite"),
                                        tint = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Playlist Dialog
    if (showCreatePlaylist) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text(txt("قائمة تشغيل جديدة", "New playlist")) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true,
                    label = { Text(txt("اسم القائمة", "Playlist name")) }
                )
            },
            confirmButton = {
                Button(
                    enabled = newPlaylistName.isNotBlank(),
                    onClick = {
                        model.createPlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylist = false
                    }
                ) { Text(txt("إنشاء", "Create")) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) { Text(txt("إلغاء", "Cancel")) }
            }
        )
    }

    // Add song to playlist sheet
    addToPlaylistSong?.let { song ->
        ModalBottomSheet(onDismissRequest = { addToPlaylistSong = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(txt("اختر قائمة التشغيل", "Choose playlist"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(song.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.playlists.isEmpty()) {
                    Text(txt("لا توجد قوائم بعد. أنشئ قائمة من تبويب «قوائمي».", "No playlists yet. Create one in Playlists."))
                } else {
                    s.playlists.forEach { summary ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    model.addToPlaylist(summary.playlist.id, song.uri.toString(), song.title)
                                    addToPlaylistSong = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(summary.playlist.name, fontWeight = FontWeight.Medium)
                                Text(txt("${summary.trackCount} مقطع", "${summary.trackCount} tracks"), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Inspect playlist tracks sheet
    inspectPlaylist?.let { pl ->
        ModalBottomSheet(onDismissRequest = { inspectPlaylist = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(pl.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (inspectTracks.isNotEmpty()) {
                        Button(onClick = {
                            model.playPlaylist(pl.id) {
                                inspectPlaylist = null
                                onSelect()
                            }
                        }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(txt("تشغيل", "Play"))
                        }
                    }
                }
                if (inspectTracks.isEmpty()) {
                    Text(
                        txt("القائمة فارغة. أضف مقاطع من المكتبة أو من شاشة المشغّل.", "Playlist is empty. Add tracks from Library or Player."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    inspectTracks.forEachIndexed { idx, track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("${idx + 1}.", color = MaterialTheme.colorScheme.primary)
                            Text(track.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { model.removeTrackFromPlaylist(track.id) }) {
                                Icon(Icons.Rounded.Close, txt("حذف", "Remove"), Modifier.size(18.dp))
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
fun Studio(s: Screen, model: PlayerModel) {
    val p = s.player
    val id = s.currentUri
    val c = model.controls

    if (p == null || id == null) {
        EmptyStateView(
            icon = Icons.Rounded.Equalizer,
            title = txt("استوديو الصوت جاهز", "Audio Studio ready"),
            subtitle = txt("شغّل ملف صوت أو فيديو أولًا لتفعيل المعادل، تعزيز الجهير، تضخيم الصوت، والعلامات المرجعية.", "Play an audio or video file to use Equalizer, Bass Boost, Loudness, A–B repeat, and Bookmarks.")
        )
        return
    }

    var bookmarkNote by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Speed & Pitch Card
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, null, tint = MaterialTheme.colorScheme.primary)
                    Text(txt("السرعة والنبرة", "Speed & Pitch"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { p.playbackParameters = PlaybackParameters.DEFAULT }) {
                    Text(stringResource(R.string.reset))
                }
            }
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
        }

        // 2. Listening Tools & A-B Repeat Card
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                Text(txt("أدوات الاستماع وتكرار A–B", "Listening & A–B Loop"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(onClick = { p.seekTo((p.currentPosition - c.seekStepSeconds * 1000L).coerceAtLeast(0L)) }) {
                    Text("-${c.seekStepSeconds}s")
                }
                FilledTonalButton(onClick = { p.seekTo(p.currentPosition + c.seekStepSeconds * 1000L) }) {
                    Text("+${c.seekStepSeconds}s")
                }
                FilterChip(
                    selected = c.skip,
                    onClick = { c.silence() },
                    leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp)) },
                    label = { Text(txt("تخطّي الصمت", "Skip silence")) }
                )
            }
            val part = c.segment
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    onClick = {
                        val pos = p.currentPosition
                        when {
                            part == null -> c.segment = Segment(id, pos)
                            part.b != null -> c.segment = null
                            pos > part.a + 200 -> c.segment = part.copy(b = pos)
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Repeat, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            part == null -> txt("تعيين البداية A", "Set point A")
                            part.b == null -> txt("تعيين النهاية B", "Set point B")
                            else -> txt("إيقاف تكرار A–B", "Stop A–B loop")
                        }
                    )
                }
                if (part != null) {
                    OutlinedButton(onClick = { c.segment = null }, shape = RoundedCornerShape(14.dp)) {
                        Text(txt("مسح", "Clear"))
                    }
                }
            }
            if (part != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("A: ${SadaFormat.clockPrecise(part.a)}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Text(
                            "B: ${part.b?.let { SadaFormat.clockPrecise(it) } ?: txt("قيد التحديد...", "Waiting...")}",
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 3. Multi-Bookmarks Card
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Bookmarks, null, tint = MaterialTheme.colorScheme.primary)
                Text(txt("العلامات المرجعية (${s.bookmarks.size})", "Bookmarks (${s.bookmarks.size})"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = bookmarkNote,
                    onValueChange = { bookmarkNote = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text(txt("ملاحظة اختيارية (مثلاً: بداية الفائدة)", "Optional note...")) }
                )
                Button(
                    onClick = {
                        model.addBookmark(p.currentPosition, bookmarkNote)
                        bookmarkNote = ""
                    },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(txt("حفظ", "Save"))
                }
            }
            if (s.bookmarks.isEmpty()) {
                Text(
                    txt("احفظ مواضع متعددة داخل المحاضرات والتلاوات للرجوع إليها بضغطة واحدة.", "Save multiple timestamps in lectures or podcasts to jump back anytime."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                s.bookmarks.forEach { mark ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { p.seekTo(mark.positionMs) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    SadaFormat.clock(mark.positionMs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = mark.label.ifBlank { txt("علامة محفوظة", "Saved mark") },
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                onClick = { model.deleteBookmark(mark.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, txt("حذف", "Delete"), Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // 4. Audio Effects Suite (EQ + BassBoost + Loudness + Reverb)
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Equalizer, null, tint = MaterialTheme.colorScheme.primary)
                    Text(txt("معادل الصوت والمؤثرات", "Equalizer & Audio DSP"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (c.bands.isNotEmpty() || c.bassSupported || c.loudnessSupported || c.reverbSupported) {
                    TextButton(onClick = { c.resetAudioEffects() }) {
                        Text(txt("تصفير الكل", "Reset all"))
                    }
                }
            }

            if (c.bands.isEmpty()) {
                Text(
                    txt("المعادل غير متاح لجلسة الصوت الحالية. ابدأ تشغيل ملف لتفعيل المعالج الصوتي للجهاز.", "Equalizer unavailable for this audio session. Start playback to attach device audio effects."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(txt("تفعيل المعادل", "Enable Equalizer"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = c.eqEnabled, onCheckedChange = { c.toggleEq(it) })
                }

                // 8 Curated Presets
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EqPreset.entries.filter { it != EqPreset.CUSTOM }.forEach { preset ->
                        FilterChip(
                            selected = c.eqPreset == preset && (c.eqEnabled || preset == EqPreset.FLAT),
                            onClick = { c.applyPreset(preset) },
                            label = { Text(txt(preset.ar, preset.en)) }
                        )
                    }
                }

                c.bands.forEachIndexed { i, band ->
                    val freqText = if (band.first >= 1000) String.format(Locale.US, "%.1f kHz", band.first / 1000f) else "${band.first} Hz"
                    val gainText = String.format(Locale.US, "%+.1f dB", band.second)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(freqText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(gainText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = band.second.coerceIn(c.range),
                            onValueChange = { c.adjust(i, it) },
                            valueRange = c.range
                        )
                    }
                }
            }

            if (c.bassSupported) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(txt("تعزيز الجهير (Bass Boost)", "Bass Boost"), fontWeight = FontWeight.Medium)
                    Text("${c.bassStrength / 10}%", color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = c.bassStrength.toFloat(),
                    onValueChange = { c.setBass(it.toInt()) },
                    valueRange = 0f..1000f
                )
            }

            if (c.loudnessSupported) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(txt("تضخيم الصوت (Loudness)", "Loudness Enhancer"), fontWeight = FontWeight.Medium)
                    Text(String.format(Locale.US, "+%.1f dB", c.loudnessGainMb / 100f), color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = c.loudnessGainMb.toFloat(),
                    onValueChange = { c.setLoudness(it.toInt()) },
                    valueRange = 0f..1500f
                )
            }

            if (c.reverbSupported) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(txt("صدى المكان (Reverb)", "Acoustic Room Reverb"), fontWeight = FontWeight.Medium)
                val rooms = listOf(
                    PresetReverb.PRESET_NONE.toInt() to txt("بدون", "None"),
                    PresetReverb.PRESET_SMALLROOM.toInt() to txt("غرفة هادئة", "Small Room"),
                    PresetReverb.PRESET_MEDIUMHALL.toInt() to txt("قاعة متوسطة", "Medium Hall"),
                    PresetReverb.PRESET_LARGEHALL.toInt() to txt("مسجد / قاعة واسعة", "Large Hall")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rooms.forEach { (presetId, name) ->
                        FilterChip(
                            selected = c.reverbPreset == presetId,
                            onClick = { c.setReverb(presetId) },
                            label = { Text(name) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun TimerPanel(c: Controls) {
    val pref = LocalContext.current.getSharedPreferences("timer", Context.MODE_PRIVATE)
    var minutes by remember { mutableStateOf(pref.getString("m", "30") ?: "30") }
    var seconds by remember { mutableStateOf("0") }
    var count by remember { mutableStateOf("1") }
    var fadeSeconds by remember { mutableIntStateOf(pref.getInt("fade", 15)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Active countdown ring
        val activeTimer = c.sleep
        if (activeTimer != null || c.tracks > 0) {
            SectionCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)) {
                if (activeTimer != null) {
                    var now by remember(activeTimer) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                    LaunchedEffect(activeTimer) {
                        while (true) {
                            delay(250)
                            now = SystemClock.elapsedRealtime()
                        }
                    }
                    val leftMs = activeTimer.left(now)
                    val totalMs = c.sleepTotalMs.coerceAtLeast(1L)
                    val progress = (leftMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    val t = (leftMs + 999) / 1000
                    val ringTrack = MaterialTheme.colorScheme.surfaceVariant
                    val ringPrimary = MaterialTheme.colorScheme.primary

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(176.dp)) {
                            val stroke = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(color = ringTrack, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = stroke)
                            drawArc(color = ringPrimary, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false, style = stroke)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                String.format(Locale.US, "%02d:%02d:%02d", t / 3600, (t / 60) % 60, t % 60),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                txt("المتبقي للإيقاف", "Remaining"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            modifier = Modifier.weight(1f),
                            onClick = { c.extendSleep(300) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.MoreTime, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(txt("+٥ دقائق", "+5 min"))
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { c.cancel() },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(txt("إلغاء المؤقت", "Cancel"))
                        }
                    }
                }
                if (c.tracks > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            txt("سيتوقف التشغيل بعد ${c.tracks} مقطع", "Stops after ${c.tracks} track(s)"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = { c.cancel() }) {
                            Text(txt("إلغاء", "Cancel"))
                        }
                    }
                }
            }
        }

        // Time-based Sleep Timer
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Bedtime, null, tint = MaterialTheme.colorScheme.primary)
                Text(txt("مؤقت النوم بالوقت", "Sleep Timer"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            val presets = listOf(5, 10, 15, 20, 30, 45, 60, 90)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { m ->
                    FilterChip(
                        selected = minutes == m.toString() && seconds == "0",
                        onClick = { minutes = m.toString(); seconds = "0" },
                        label = { Text(txt("$m د", "${m}m")) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it.filter(Char::isDigit).take(4) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    label = { Text(txt("دقائق", "Minutes")) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = seconds,
                    onValueChange = { seconds = it.filter(Char::isDigit).take(2) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    label = { Text(txt("ثوانٍ", "Seconds")) },
                    singleLine = true
                )
            }
            Text(txt("تلاشي الصوت قبل الإيقاف", "Fade-out before pause"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0 to txt("بدون", "Off"), 10 to txt("١٠ ث", "10s"), 15 to txt("١٥ ث", "15s"), 30 to txt("٣٠ ث", "30s")).forEach { (secOpt, name) ->
                    FilterChip(
                        selected = fadeSeconds == secOpt,
                        onClick = {
                            fadeSeconds = secOpt
                            pref.edit().putInt("fade", secOpt).apply()
                        },
                        label = { Text(name) }
                    )
                }
            }
            val sec = seconds.toIntOrNull() ?: 0
            val total = (minutes.toIntOrNull() ?: 0) * 60 + sec
            Button(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                enabled = total > 0 && sec < 60,
                onClick = {
                    pref.edit().putString("m", minutes).apply()
                    c.start(total, fadeSeconds)
                }
            ) {
                Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(txt("تشغيل المؤقت أو تحديثه", "Start or update timer"))
            }
        }

        // Track-count Sleep Timer
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.secondary)
                Text(txt("الإيقاف بعد عدد مقاطع", "Stop after tracks"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1 to txt("نهاية الحالي", "Current track"), 2 to txt("مقطعان", "2 tracks"), 3 to txt("٣ مقاطع", "3 tracks"), 5 to txt("٥ مقاطع", "5 tracks")).forEach { (n, label) ->
                    FilterChip(
                        selected = count == n.toString(),
                        onClick = { count = n.toString() },
                        label = { Text(label) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it.filter(Char::isDigit).take(3) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    label = { Text(txt("عدد المقاطع بما فيها الحالي", "Tracks including current")) },
                    singleLine = true
                )
                FilledTonalButton(
                    enabled = (count.toIntOrNull() ?: 0) > 0,
                    onClick = {
                        c.cancel()
                        c.tracks = count.toInt()
                    },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(txt("تفعيل", "Activate"))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
