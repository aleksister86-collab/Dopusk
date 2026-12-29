package com.example.dopusk2

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image as PhotoImage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppTheme { DopuskScreen() } }
    }
}

// ---------- данные ----------

data class Question(val disc: String, val num: String, val text: String, val answers: List<String>) {
    val key = norm(num)
    val blob: String by lazy {
        (disc + " " + num + " " + text + " " + answers.joinToString(" ")).lowercase().replace('ё', 'е')
    }
}

/** Поиск по словам: каждое слово должно встретиться в номере, тексте вопроса, ответах или названии раздела. */
fun searchText(all: List<Question>, query: String): List<Question> {
    val words = query.lowercase().replace('ё', 'е').split(' ', '\n').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return all.filter { q -> words.all { w -> q.blob.contains(w) } }.take(500)
}

/** Нормализация: регистр, пробелы, похожие латинские буквы → русские, разные тире → «-». */
fun norm(s: String): String {
    val sb = StringBuilder()
    for (c0 in s.lowercase()) {
        if (c0.isWhitespace() || c0 == '\u00a0') continue
        val c = when (c0) {
            'a' -> 'а'; 'b' -> 'в'; 'c' -> 'с'; 'e' -> 'е'; 'k' -> 'к'; 'm' -> 'м'
            'n' -> 'н'; 'o' -> 'о'; 'p' -> 'р'; 't' -> 'т'; 'x' -> 'х'; 'y' -> 'у'
            'ё' -> 'е'
            '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2212' -> '-'
            else -> c0
        }
        sb.append(c)
    }
    return sb.toString()
}

fun loadQuestions(ctx: android.content.Context): List<Question> {
    val raw = ctx.assets.open("questions.json").bufferedReader().use { it.readText() }
    val arr = JSONArray(raw)
    return List(arr.length()) { i ->
        val r = arr.getJSONArray(i)
        Question(
            r.getString(0), r.getString(1), r.getString(2),
            r.getString(3).split(" | ").map { it.trim() }.filter { it.isNotEmpty() }
        )
    }
}

/**
 * Порядок выдачи: точное совпадение номера, затем номера, которые начинаются с запроса
 * («1.4» найдёт 1.4.(1), 1.4.(2)…, но не 1.41), затем номера с приставкой («табл. 8.1», «Кадр 1.3»).
 */
fun search(all: List<Question>, query: String): List<Question> {
    val k = norm(query)
    if (k.isEmpty()) return emptyList()
    val digitEnd = k.last().isDigit()
    val digitStart = k.first().isDigit()
    val exact = ArrayList<Question>()
    val prefix = ArrayList<Question>()
    val inside = ArrayList<Question>()
    for (q in all) {
        val key = q.key
        if (key == k) { exact.add(q); continue }
        if (key.startsWith(k)) {
            if (!(digitEnd && key[k.length].isDigit())) prefix.add(q)
            continue
        }
        var from = 0
        while (true) {
            val at = key.indexOf(k, from)
            if (at < 0) break
            val before = if (at > 0) key[at - 1] else ' '
            val afterIdx = at + k.length
            val after = if (afterIdx < key.length) key[afterIdx] else ' '
            val before2 = if (at > 1) key[at - 2] else ' '
            val okBefore = !digitStart || !(before.isDigit() || (before == '.' && before2.isDigit()))
            val okAfter = !digitEnd || !after.isDigit()
            if (okBefore && okAfter) { inside.add(q); break }
            from = at + 1
        }
    }
    return (exact + prefix + inside).take(3000)
}

// ---------- тема ----------

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF9DB8FF))
        else -> lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF1E5BD8))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

// ---------- экран ----------

val RedCrossColor = Color(0xFFD32F2F)

@Composable
fun RedCross(size: androidx.compose.ui.unit.Dp, onClick: (() -> Unit)? = null) {
    val base = Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(RedCrossColor)
    Box(
        if (onClick != null) base.clickable(onClick = onClick) else base,
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = size * 0.58f, height = size * 0.18f).background(Color.White))
        Box(Modifier.size(width = size * 0.18f, height = size * 0.58f).background(Color.White))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DopuskScreen() {
    val ctx = LocalContext.current
    var all by remember { mutableStateOf<List<Question>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var textMode by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Question>?>(null) }
    var disc by remember { mutableStateOf<String?>(null) }
    var showPosters by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { loadQuestions(ctx) } }

    // живой поиск с небольшой задержкой, чтобы не считать на каждое нажатие
    LaunchedEffect(input, textMode, all) {
        if (all.isEmpty()) return@LaunchedEffect
        if (input.isBlank()) { results = null; return@LaunchedEffect }
        delay(200)
        val q = input
        val byText = textMode
        results = withContext(Dispatchers.Default) { if (byText) searchText(all, q) else search(all, q) }
        disc = null
    }

    LaunchedEffect(textMode) {
        if (textMode) {
            delay(100)
            try { focus.requestFocus() } catch (e: Exception) { }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Допуск — ответы", fontWeight = FontWeight.SemiBold) },
                actions = { RedCross(40.dp) { showPosters = true }; Spacer(Modifier.width(12.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (textMode) {
                        TextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("Слово из вопроса или раздел (например: газ)") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = {
                                TextButton(onClick = { textMode = false; input = ""; results = null }) { Text("№") }
                            }
                        )
                    } else {
                        QueryField(input, enabled = all.isNotEmpty(), onToggle = { textMode = true; input = ""; results = null })
                        Spacer(Modifier.height(8.dp))
                        Keyboard(
                            onKey = { input += it },
                            onBackspace = { input = input.dropLast(1) },
                            onClear = { input = ""; results = null },
                            onSearch = { results = search(all, input); disc = null }
                        )
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val res = results
            when {
                all.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                res == null -> Hint(
                    if (textMode) "Введите слово из вопроса\nнапример: газопровод" else "Введите номер вопроса\nнапример: 1.4.(1)",
                    "База: ${all.size} вопросов"
                )
                res.isEmpty() -> Hint("Ничего не найдено", if (textMode) "Попробуйте другое слово" else "Проверьте номер вопроса")
                else -> {
                    val discs = remember(res) { res.map { it.disc }.distinct() }
                    val shown = remember(res, disc) { if (disc == null) res else res.filter { it.disc == disc } }
                    Column {
                        if (discs.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    FilterChip(disc == null, { disc = null }, label = { Text("Все (${res.size})") })
                                }
                                items(discs) { d ->
                                    FilterChip(disc == d, { disc = d }, label = { Text(d) })
                                }
                            }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) { items(shown) { QuestionCard(it) } }
                    }
                }
            }
        }
    }

    if (showPosters) PostersDialog { showPosters = false }
}

@Composable
fun Hint(title: String, sub: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = .6f))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun QueryField(value: String, enabled: Boolean, onToggle: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().height(46.dp)
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        if (enabled) "Номер вопроса (например: 2.1.1)" else "Загрузка базы…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
            TextButton(onClick = onToggle) { Text("Aa") }
        }
    }
}

@Composable
fun QuestionCard(q: Question) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    q.disc, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text("№ ${q.num}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            if (q.text.isBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Image, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Вопрос в виде рисунка/схемы (по номеру)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(q.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PhotoBlock(q)
            Spacer(Modifier.height(12.dp))
            if (q.answers.isEmpty()) {
                Text("Ответ не указан", color = MaterialTheme.colorScheme.error)
            }
            q.answers.forEach { a ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = androidx.compose.ui.graphics.Color(0xFF2E9E5B))
                    Spacer(Modifier.width(8.dp))
                    Text(a, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

// ---------- клавиатура ----------

@Composable
fun Keyboard(onKey: (String) -> Unit, onBackspace: () -> Unit, onClear: () -> Unit, onSearch: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    fun tap(action: () -> Unit) = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); action() }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("1", onClick = tap { onKey("1") }); Key("2", onClick = tap { onKey("2") }); Key("3", onClick = tap { onKey("3") })
            Key("4", onClick = tap { onKey("4") }); Key("5", onClick = tap { onKey("5") })
            Key(icon = true, onClick = tap(onBackspace), onLongClick = onClear)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("6", onClick = tap { onKey("6") }); Key("7", onClick = tap { onKey("7") }); Key("8", onClick = tap { onKey("8") })
            Key("9", onClick = tap { onKey("9") }); Key("0", onClick = tap { onKey("0") })
            Key(".", onClick = tap { onKey(".") }, tonal = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("(", onClick = tap { onKey("(") }, tonal = true); Key(")", onClick = tap { onKey(")") }, tonal = true)
            Key("-", onClick = tap { onKey("-") }, tonal = true); Key("п", onClick = tap { onKey("п") }, tonal = true)
            Key("н", onClick = tap { onKey("н") }, tonal = true); Key("к", onClick = tap { onKey("к") }, tonal = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("р", onClick = tap { onKey("р") }, tonal = true)
            Key("НАЙТИ", onClick = tap(onSearch), primary = true, small = true, weight = 5f)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RowScope.Key(
    label: String = "",
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    icon: Boolean = false,
    tonal: Boolean = false,
    primary: Boolean = false,
    small: Boolean = false,
    weight: Float = 1f
) {
    val cs = MaterialTheme.colorScheme
    val bg = when {
        primary -> cs.primary
        icon -> cs.secondaryContainer
        tonal -> cs.surfaceContainerHigh
        else -> cs.surfaceContainerLowest
    }
    val fg = when {
        primary -> cs.onPrimary
        icon -> cs.onSecondaryContainer
        else -> cs.onSurface
    }
    Box(
        Modifier.weight(weight).height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        if (icon) Icon(Icons.AutoMirrored.Rounded.Backspace, "Стереть", tint = fg, modifier = Modifier.size(22.dp))
        else Text(label, color = fg, fontSize = if (small) 15.sp else 20.sp, fontWeight = if (primary) FontWeight.Bold else FontWeight.Normal)
    }
}

// ---------- фото к вопросам ----------

object Photos {
    private var index: org.json.JSONObject? = null

    private fun idx(ctx: android.content.Context): org.json.JSONObject {
        index?.let { return it }
        val o = try {
            org.json.JSONObject(ctx.assets.open("photos_index.json").bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        index = o
        return o
    }

    fun posters(ctx: android.content.Context): List<Poster> {
        val a = idx(ctx).optJSONArray("@posters") ?: return emptyList()
        return List(a.length()) { i ->
            val p = a.getJSONArray(i)
            Poster(p.getLong(0), p.getInt(1), p.getString(2))
        }
    }

    fun refs(ctx: android.content.Context, q: Question): List<Pair<Long, Int>> {
        val a = idx(ctx).optJSONArray(q.disc + "|" + q.num) ?: return emptyList()
        return List(a.length()) { i ->
            val p = a.getJSONArray(i)
            Pair(p.getLong(0), p.getInt(1))
        }
    }

    fun read(ctx: android.content.Context, off: Long, len: Int): ByteArray? {
        try {
            ctx.assets.openFd("photos.bin").use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).use { fis ->
                    val ch = fis.channel
                    ch.position(fd.startOffset + off)
                    val buf = java.nio.ByteBuffer.allocate(len)
                    while (buf.hasRemaining()) {
                        if (ch.read(buf) < 0) break
                    }
                    return buf.array()
                }
            }
        } catch (e: Exception) {
            // запасной путь, если файл оказался сжатым
        }
        return try {
            ctx.assets.open("photos.bin").use { s ->
                var left = off
                while (left > 0) {
                    val n = s.skip(left)
                    if (n <= 0) break
                    left -= n
                }
                val b = ByteArray(len)
                var got = 0
                while (got < len) {
                    val n = s.read(b, got, len - got)
                    if (n < 0) break
                    got += n
                }
                b
            }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun PhotoBlock(q: Question) {
    val ctx = LocalContext.current
    val refs = remember(q.disc, q.num) { Photos.refs(ctx, q) }
    if (refs.isNotEmpty()) {
        var zoom by remember { mutableStateOf<Int?>(null) }
        val bitmaps by produceState<List<android.graphics.Bitmap>>(emptyList(), q.disc, q.num) {
            value = withContext(Dispatchers.IO) {
                refs.mapNotNull { r -> PhotoCache.get(ctx, r.first, r.second, 1) }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            bitmaps.forEachIndexed { i, bmp ->
                PhotoImage(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { zoom = i }
                )
            }
        }
        val z = zoom
        if (z != null) {
            val bmp = bitmaps.getOrNull(z)
            if (bmp != null) ZoomDialog(bmp) { zoom = null }
        }
    }
}

@Composable
fun ZoomDialog(bmp: android.graphics.Bitmap, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var scale by remember { mutableStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PhotoImage(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            scale = (scale * zoomChange).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale, scaleY = scale,
                        translationX = offset.x, translationY = offset.y
                    )
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color.White)
            }
        }
    }
}


// ---------- кэш картинок ----------

object PhotoCache {
    private val cache = object : android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
    }

    fun get(ctx: android.content.Context, off: Long, len: Int, sample: Int): android.graphics.Bitmap? {
        val k = "$off:$sample"
        cache.get(k)?.let { return it }
        val bytes = Photos.read(ctx, off, len) ?: return null
        val opts = BitmapFactory.Options()
        opts.inSampleSize = sample
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        cache.put(k, b)
        return b
    }
}

// ---------- плакаты по первой помощи (красный крест) ----------

data class Poster(val off: Long, val len: Int, val title: String)

@Composable
fun PostersDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val posters = remember { Photos.posters(ctx) }
    var open by remember { mutableStateOf<Int?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RedCross(30.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Первая помощь: плакаты",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть") }
                }
                if (posters.isEmpty()) {
                    Hint("Плакаты не найдены", "Файл photos_index.json без раздела плакатов")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(posters) { i, p -> PosterThumb(p) { open = i } }
                    }
                }
            }
        }
    }
    val o = open
    if (o != null) PosterViewer(posters, o) { open = null }
}

@Composable
fun PosterThumb(p: Poster, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, p.off) {
        value = withContext(Dispatchers.IO) { PhotoCache.get(ctx, p.off, p.len, 2) }
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val b = bmp
                if (b != null) {
                    PhotoImage(
                        bitmap = b.asImageBitmap(),
                        contentDescription = p.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Text(
                p.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}

@Composable
fun PosterViewer(posters: List<Poster>, start: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var i by remember { mutableStateOf(start) }
    val p = posters[i]
    val bmp by produceState<android.graphics.Bitmap?>(null, p.off) {
        value = withContext(Dispatchers.IO) { PhotoCache.get(ctx, p.off, p.len, 1) }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember(i) { mutableStateOf(1f) }
        var offset by remember(i) { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val b = bmp
            if (b != null) {
                PhotoImage(
                    bitmap = b.asImageBitmap(),
                    contentDescription = p.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(i) {
                            detectTransformGestures { _, pan, zoomChange, _ ->
                                scale = (scale * zoomChange).coerceIn(1f, 5f)
                                offset = if (scale <= 1f) Offset.Zero else offset + pan
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale, scaleY = scale,
                            translationX = offset.x, translationY = offset.y
                        )
                )
            }
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding()
                    .background(Color(0x99000000)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(p.title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть", tint = Color.White) }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                    .background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = { if (i > 0) i-- }, enabled = i > 0) { Text("‹ Назад", color = Color.White) }
                Text("${i + 1} / ${posters.size}", color = Color.White)
                TextButton(onClick = { if (i < posters.size - 1) i++ }, enabled = i < posters.size - 1) { Text("Вперёд ›", color = Color.White) }
            }
        }
    }
}
