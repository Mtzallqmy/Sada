package app.sada

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun label(ar: String, en: String) = if (LocalConfiguration.current.locales[0].language == "ar") ar else en

@Composable
fun Shelf(model: PlayerModel, onSelect: () -> Unit) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<List<Song>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    LaunchedEffect(refresh) { data = ctx.catalog() }
    var search by remember { mutableStateOf("") }
    var category by remember { mutableIntStateOf(0) }
    val prefs = remember { ctx.getSharedPreferences("stars",Context.MODE_PRIVATE) }
    var stars by remember { mutableStateOf(prefs.all.keys.toSet()) }
    val shown = remember(data,search,category,stars) { data.orEmpty().filter {
        (it.title.contains(search,true) || it.folder.contains(search,true)) &&
            when(category) {
                1 -> !it.video
                2 -> it.video
                3 -> it.uri.toString() in stars
                else -> true
            }
    } }
    OutlinedTextField(search,{ search = it },Modifier.fillMaxWidth(),
        label = { Text(label("ابحث بالاسم أو المجلد","Search file or folder")) },singleLine = true)
    Options(listOf(label("الكل","All"),label("الصوت","Audio"),label("الفيديو","Video"),label("المفضلة","Favorites")),category) { category = it }
    TextButton(onClick = {
        val names = if (android.os.Build.VERSION.SDK_INT >= 33)
            arrayOf("android.permission.READ_MEDIA_AUDIO","android.permission.READ_MEDIA_VIDEO")
        else arrayOf("android.permission.READ_EXTERNAL_STORAGE")
        if (names.all { ctx.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }) refresh++
        else permissions.launch(names)
    }) { Text(label("فحص وسائط الجهاز","Scan device media")) }
    if (data == null) LinearProgressIndicator()
    else if (shown.isEmpty()) Text(label("لا توجد ملفات مطابقة","No matching files"))
    LazyColumn {
        items(shown,key={it.uri.toString()}) { song ->
            val key = song.uri.toString()
            Row {
                Column(Modifier.weight(1f).clickable {
                    model.load(listOf(song.uri),true)
                    onSelect()
                }.padding(vertical=10.dp)) {
                    Text(song.title,maxLines=2)
                    Text(song.folder,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
                }
                TextButton(onClick={
                    if (key in stars) { prefs.edit().remove(key).apply(); stars = stars-key }
                    else { prefs.edit().putBoolean(key,true).apply(); stars = stars+key }
                }) { Text(if (key in stars) "★" else "☆",style=MaterialTheme.typography.headlineSmall) }
            }
        }
    }
}

@Composable
fun Options(names: List<String>, selected: Int, action: (Int)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i,name -> FilterChip(selected==i,{ action(i) },{ Text(name) }) }
    }
}

@Composable
fun Studio(s: Screen,c: Controls) {
    val p = s.player ?: return
    val id = p.currentMediaItem?.mediaId ?: return
    val prefs = LocalContext.current.getSharedPreferences("marks",Context.MODE_PRIVATE)
    var point by remember(id) { mutableLongStateOf(prefs.getLong(id,-1)) }
    Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(label("أدوات الاستماع","Listening tools"),style=MaterialTheme.typography.titleLarge)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick={ p.seekBack() }) { Text("−${p.seekBackIncrement/1000}s") }
            TextButton(onClick={ p.seekForward() }) { Text("+${p.seekForwardIncrement/1000}s") }
            FilterChip(c.skip,{ c.silence() },{ Text(label("تخطّي الصمت","Skip silence")) })
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            val part = c.segment
            OutlinedButton(onClick={
                val pos = p.currentPosition
                when {
                    part == null -> c.segment = Segment(id,pos)
                    part.b != null -> c.segment = null
                    pos > part.a + 200 -> c.segment = part.copy(b=pos)
                }
            }) { Text(when { part==null -> label("البداية A","Set A"); part.b==null -> label("النهاية B","Set B"); else -> label("إلغاء التكرار","Clear loop") }) }
            TextButton(onClick={ point=p.currentPosition; prefs.edit().putLong(id,point).apply() }) { Text(label("حفظ الموضع","Bookmark")) }
            if (point>=0) TextButton(onClick={p.seekTo(point)}) { Text("↩ ${point/1000}s") }
        }
        if (c.segment!=null) TextButton(onClick={c.segment=null}) { Text(label("مسح المقطع","Clear segment")) }
        HorizontalDivider()
        Text(label("معادل الصوت","Equalizer"),style=MaterialTheme.typography.titleLarge)
        if (c.bands.isEmpty()) Text(label("المعادل غير متاح لجلسة الصوت الحالية","No equalizer for this session"))
        else {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf(label("طبيعي","Flat"),label("جهير","Bass"),label("وضوح","Speech")).forEachIndexed { preset,name ->
                    TextButton(onClick={ c.bands.forEachIndexed { i,b ->
                        c.adjust(i,when { preset==1 && b.first<250 -> 4f; preset==2 && b.first in 800..4000 -> 3f; else -> 0f })
                    } }) { Text(name) }
                }
            }
            c.bands.forEachIndexed { i,b ->
                Text("${b.first} Hz    ${b.second} dB")
                Slider(b.second.coerceIn(c.range),{c.adjust(i,it)},valueRange=c.range)
            }
        }
    }
}

@Composable
fun TimerPanel(c: Controls) {
    val pref = LocalContext.current.getSharedPreferences("timer",Context.MODE_PRIVATE)
    var minutes by remember { mutableStateOf(pref.getString("m","30") ?: "30") }
    var seconds by remember { mutableStateOf("0") }
    var count by remember { mutableStateOf("1") }
    var fade by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label("مؤقت النوم","Sleep timer"),style=MaterialTheme.typography.headlineSmall)
        c.sleep?.let { timer ->
            var now by remember(timer) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
            LaunchedEffect(timer) { while(true) { delay(250); now=SystemClock.elapsedRealtime() } }
            val t=(timer.left(now)+999)/1000
            Text("%02d:%02d:%02d".format(t/3600,t/60%60,t%60),style=MaterialTheme.typography.displayMedium,color=MaterialTheme.colorScheme.primary)
        }
        if (c.tracks>0) Text(label("المقاطع المتبقية","Tracks left")+"  "+c.tracks)
        if(c.sleep!=null || c.tracks>0) OutlinedButton(onClick={c.cancel()}) { Text(label("إلغاء المؤقت","Cancel timer")) }
        Options(listOf("10 min","20 min","30 min","60 min"),-1) { minutes=listOf("10","20","30","60")[it]; seconds="0" }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(minutes,{ minutes=it.filter(Char::isDigit).take(4) },Modifier.weight(1f),label={Text(label("دقائق","Minutes"))})
            OutlinedTextField(seconds,{ seconds=it.filter(Char::isDigit).take(2) },Modifier.weight(1f),label={Text(label("ثوانٍ","Seconds"))})
        }
        FilterChip(fade,{fade=!fade},{Text(label("تلاشي الصوت خلال آخر ١٥ ثانية","Fade over last 15 seconds"))})
        val sec=seconds.toIntOrNull() ?: 0
        val total=(minutes.toIntOrNull() ?: 0)*60+sec
        Button(enabled=total>0 && sec<60,onClick={pref.edit().putString("m",minutes).apply();c.start(total,fade)}) {
            Text(label("تشغيل المؤقت أو تعديله","Start or update timer"))
        }
        HorizontalDivider()
        OutlinedTextField(count,{count=it.filter(Char::isDigit).take(3)},label={Text(label("عدد المقاطع بما فيها الحالي","Tracks including current"))})
        OutlinedButton(enabled=(count.toIntOrNull() ?: 0)>0,onClick={c.cancel();c.tracks=count.toInt()}) {
            Text(label("التوقف بعد المقاطع","Stop after tracks"))
        }
    }
}
