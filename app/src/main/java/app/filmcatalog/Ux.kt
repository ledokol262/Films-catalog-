@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.launch

private val TABS = listOf("catalog" to "Каталог", "discover" to "Новинки", "search" to "Поиск", "inbox" to "Находки", "plan" to "Расписание")

object Ui {
    private var ctx: Context? = null
    var speed by mutableStateOf(1f)
    var anim by mutableStateOf(true)
    var off by mutableStateOf(setOf<String>())
    var sessions by mutableStateOf(true)
    var mangaDay by mutableStateOf(0)
    var widgetN by mutableStateOf(5)
    var tint by mutableStateOf(1f)
    var shine by mutableStateOf(1f)
    var vibe by mutableStateOf(1f)
    var leftHand by mutableStateOf(false)
    var autoPull by mutableStateOf(true)
    var addRemote by mutableStateOf(true)
    var schedule by mutableStateOf(false)
    var nEpisodes by mutableStateOf(false)
    var nSeasons by mutableStateOf(false)
    var fab by mutableStateOf(true)
    var quickWatch by mutableStateOf(true)
    var seasons by mutableStateOf(true)
    var defaults by mutableStateOf(mapOf<String, String>())
    var below by mutableStateOf(false)
    var blocks by mutableStateOf(listOf("sites", "act", "rel", "dub", "fix"))
    var useApps by mutableStateOf(true)
    var round by mutableStateOf(true)
    var barCollapsed by mutableStateOf(false)
    var font by mutableStateOf(1f)
    var quality by mutableStateOf(1f)
    var barH by mutableStateOf(56f)
    var amoled by mutableStateOf(false)
    var topFilters by mutableStateOf(false)
    var detailBar by mutableStateOf(true)
    var autoHide by mutableStateOf(false)
    var haptic by mutableStateOf(true)
    var labels by mutableStateOf(true)
    var titles by mutableStateOf(true)
    var badges by mutableStateOf(true)
    var corner by mutableStateOf(18f)
    var blur by mutableStateOf(36f)
    var dim by mutableStateOf(0.55f)
    var wall by mutableStateOf("")
    var viewBtn by mutableStateOf(true)
    var continueRow by mutableStateOf(true)
    var order by mutableStateOf(TABS.map { it.first })
    var hidden by mutableStateOf(setOf<String>())

    fun load(c: Context) {
        ctx = c.applicationContext
        Lang.load(c.applicationContext)
        ShikiSync.load(c.applicationContext)
        YummySync.load(c.applicationContext)
        val p = c.getSharedPreferences("ui", 0)
        speed = p.getFloat("speed", 1f)
        anim = p.getBoolean("anim", true)
        Diary.entries = (p.getString("diary", "") ?: "").split("\n").filter { it.isNotEmpty() }
        off = (p.getString("off", "") ?: "").split(",").toSet()
        autoHide = p.getBoolean("hide2", false)
        sessions = p.getBoolean("sessions", true); mangaDay = p.getInt("mangaDay", 0); widgetN = p.getInt("widgetN", 5)
        Sessions.load(c.applicationContext)
        tint = p.getFloat("tint", 1f); shine = p.getFloat("shine", 1f); vibe = p.getFloat("vibe", 1f)
        leftHand = p.getBoolean("leftHand", false)
        autoPull = p.getBoolean("autoPull", true); addRemote = p.getBoolean("addRemote", true)
        schedule = p.getBoolean("schedule", false); nEpisodes = p.getBoolean("nEpisodes", false); nSeasons = p.getBoolean("nSeasons", false)
        CheckJob.schedule(c.applicationContext)
        fab = p.getBoolean("fab", true); quickWatch = p.getBoolean("quick", true); seasons = p.getBoolean("seasons", true)
        defaults = listOf("movie", "tv", "anime", "manga", "book").associateWith { p.getString("def_" + it, "") ?: "" }
        below = p.getBoolean("below", false)
        val order0 = listOf("sites", "act", "rel", "dub", "fix")
        blocks = ((p.getString("blocks", "") ?: "").split(",").filter { it in order0 } + order0).distinct()
        useApps = p.getBoolean("apps", true); round = p.getBoolean("round", true)
        barCollapsed = p.getBoolean("collapsed", false); font = p.getFloat("font", 1f)
        quality = p.getFloat("quality", 1f); barH = p.getFloat("barh", 56f)
        amoled = p.getBoolean("amoled", false)
        topFilters = p.getBoolean("topf", false); detailBar = p.getBoolean("dbar", true)
        haptic = p.getBoolean("haptic", true); labels = p.getBoolean("labels", true)
        titles = p.getBoolean("titles", true); badges = p.getBoolean("badges", true)
        corner = p.getFloat("corner", 18f); blur = p.getFloat("blur", 36f)
        dim = p.getFloat("dim", 0.55f); wall = p.getString("wall", "") ?: ""
        viewBtn = p.getBoolean("view", true)
        continueRow = p.getBoolean("cont", true)
        val saved = (p.getString("order", "") ?: "").split(",").filter { k -> TABS.any { it.first == k } }
        order = (saved + TABS.map { it.first }).distinct()
        hidden = (p.getString("hidden", "") ?: "").split(",").filter { it.isNotEmpty() && it != "catalog" }.toSet()
    }

    fun save() {
        ctx?.getSharedPreferences("ui", 0)?.edit()?.apply {
            putBoolean("sessions", sessions); putInt("mangaDay", mangaDay); putInt("widgetN", widgetN)
            putFloat("tint", tint); putFloat("shine", shine); putFloat("vibe", vibe); putBoolean("leftHand", leftHand)
            putBoolean("autoPull", autoPull); putBoolean("addRemote", addRemote); putBoolean("schedule", schedule)
            putBoolean("nEpisodes", nEpisodes); putBoolean("nSeasons", nSeasons)
            putBoolean("fab", fab); putBoolean("quick", quickWatch); putBoolean("seasons", seasons)
            defaults.forEach { (type, name) -> putString("def_" + type, name) }
        }?.apply()
        ctx?.getSharedPreferences("ui", 0)?.edit()?.putFloat("speed", speed)?.putBoolean("anim", anim)
            ?.putBoolean("cont", continueRow)?.putBoolean("view", viewBtn)?.putBoolean("hide2", autoHide)?.putBoolean("topf", topFilters)?.putBoolean("amoled", amoled)?.putBoolean("apps", useApps)?.putBoolean("below", below)?.putString("blocks", blocks.joinToString(","))?.putBoolean("round", round)
            ?.putBoolean("collapsed", barCollapsed)?.putFloat("font", font)?.putFloat("quality", quality)?.putFloat("barh", barH)?.putBoolean("dbar", detailBar)?.putBoolean("haptic", haptic)?.putBoolean("labels", labels)
            ?.putBoolean("titles", titles)?.putBoolean("badges", badges)?.putFloat("corner", corner)
            ?.putFloat("blur", blur)?.putFloat("dim", dim)?.putString("wall", wall)?.putString("diary", Diary.entries.joinToString("\n"))?.putString("off", off.joinToString(","))?.putString("order", order.joinToString(","))
            ?.putString("hidden", hidden.joinToString(","))?.apply()
    }
}

// Потянуть вниз, чтобы обновить
@Composable
fun PullBox(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val s = rememberPullToRefreshState()
    if (s.isRefreshing) LaunchedEffect(Unit) {
        try { onRefresh() } finally { s.endRefresh() }
    }
    Box(modifier.clipToBounds().nestedScroll(s.nestedScrollConnection)) {
        content()
        PullToRefreshContainer(state = s, modifier = Modifier.align(Alignment.TopCenter))
    }
}

// Прокрутка ленты с настраиваемой скоростью
@Composable
fun feedFling(): FlingBehavior {
    val base = ScrollableDefaults.flingBehavior()
    val k = Ui.speed
    return remember(base, k) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
                with(base) { performFling(initialVelocity * k) }
        }
    }
}

// Прячет панель при прокрутке вниз и возвращает при прокрутке вверх
class BarScroll {
    var visible by mutableStateOf(true)
    val conn = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!Ui.autoHide) visible = true
            else if (available.y < -12f) visible = false
            else if (available.y > 12f) visible = true
            return Offset.Zero
        }
    }
}

// Нижняя панель: свой вид для каждого стиля, листается пальцем
@Composable
fun BottomBar(tab: String, inbox: Int, visible: Boolean, onTab: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val d = LocalDesign.current
    val keys = Ui.order.filter { (it !in Ui.hidden || it == tab) && (it != "plan" || Ui.schedule) }
    val current by rememberUpdatedState(tab)
    val select by rememberUpdatedState(onTab)
    val material = d.id == "material"
    val shape = when (d.id) {
        "material" -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        "oneui" -> RoundedCornerShape(36.dp)
        else -> RoundedCornerShape(32.dp)
    }
    val h = (if (d.id == "oneui") Ui.barH + 8f else if (d.id == "material") Ui.barH + 4f else Ui.barH).dp
    val frame = when (d.id) {
        "material" -> Modifier.fillMaxWidth().shadow(12.dp, shape)
            .background(androidx.compose.ui.graphics.lerp(cs.surface, cs.primary, 0.08f), shape)
            .border(1.dp, Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.25f), Color.Transparent)), shape)
            .navigationBarsPadding()
        "oneui" -> Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)
            .fillMaxWidth().shadow(6.dp, shape).background(cs.surface, shape)
        else -> Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth().liquidGlass(AppBackdrop, shape)
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    var down by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    fun buzz() { if (Ui.haptic) vibrate(view.context, 16) }
    val squish by animateFloatAsState(if (drag != null && Ui.anim) 0.97f else 1f, spring(0.5f, 450f), label = "squish")
    AnimatedVisibility(visible, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        BoxWithConstraints(Modifier.graphicsLayer { scaleX = squish; scaleY = squish }.then(frame).padding(6.dp)) {
            val w = maxWidth / keys.size
            val fx = drag?.let { with(LocalDensity.current) { it.toDp() } - w / 2 }?.coerceIn(0.dp, maxWidth - w)
            val pos by animateDpAsState(
                fx ?: (w * keys.indexOf(tab).coerceAtLeast(0)),
                if (!Ui.anim) snap() else spring(dampingRatio = 0.72f, stiffness = if (drag != null) 1500f else 380f), label = "pos"
            )
            val gap = (fx ?: (w * keys.indexOf(tab).coerceAtLeast(0))) - pos
            val extra = (if (gap < 0.dp) -gap else gap).coerceAtMost(w * 0.8f) * 0.6f
            val pillX = if (gap < 0.dp) pos - extra else pos
            val lift by animateFloatAsState(if ((down || drag != null) && Ui.anim) 1f else 0f, spring(0.55f, 420f), label = "lift")
            val lens = Modifier.graphicsLayer { scaleX = 1f + 0.12f * lift; scaleY = 1f + 0.2f * lift }
            val hover = drag?.let { d0 -> with(LocalDensity.current) { (d0 / w.toPx()).toInt() } }
            if (material) Box(
                Modifier.offset(x = pillX + (w - 64.dp) / 2, y = if (Ui.labels) (h - 46.dp) / 2 - 4.dp else h / 2 - 16.dp)
                    .size(64.dp + extra, 32.dp).graphicsLayer { scaleX = 1f + 0.12f * lift; scaleY = 1f + 0.12f * lift }
                    .background(cs.secondaryContainer, CircleShape)
            ) else Box(
                Modifier.offset(x = pillX).width(w + extra).then(lens).border(1.5.dp, Color.White.copy(alpha = (0.6f * lift).coerceIn(0f, 1f)), shape).height(h).background(
                    Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.28f), cs.primary.copy(alpha = 0.10f))), shape
                )
            )
            Row(Modifier.pointerInput(keys) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val step = size.width.toFloat() / keys.size
                    fun index(px: Float) = (px / step).toInt().coerceIn(0, keys.size - 1)
                    var x = first.position.x
                    drag = x; down = true; buzz()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        if (index(change.position.x) != index(x)) buzz()
                        x = change.position.x
                        drag = x
                        change.consume()
                        if (!change.pressed) break
                    }
                    drag = null; down = false
                    select(keys[index(x)])
                }
            }) {
                keys.forEach { key ->
                    val on = if (hover != null) keys.indexOf(key) == hover else key == tab
                    val k by animateFloatAsState(
                        if (on && Ui.anim) 1.18f else 1f, spring(dampingRatio = 0.42f, stiffness = 450f), label = "pop"
                    )
                    val tint = if (on) cs.primary else cs.onSurfaceVariant
                    Column(
                        Modifier.width(w).height(h).semantics { onClick { select(key); true } },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.graphicsLayer {
                            scaleX = k; scaleY = k
                            translationY = -(k - 1f) * 18.dp.toPx()
                            rotationZ = (k - 1f) * if (key == "search") -60f else 0f
                        }) {
                            val res = when (key) {
                                "discover" -> R.drawable.ic_discover
                                "search" -> R.drawable.ic_search
                                "inbox" -> R.drawable.ic_inbox
                                "plan" -> R.drawable.ic_plan
                                else -> R.drawable.ic_catalog
                            }
                            val icon = if (material && on) cs.onSecondaryContainer else tint
                            if (key == "inbox" && inbox > 0) BadgedBox(badge = { Badge { Text("$inbox") } }) { Ic(res, tint = icon) }
                            else Ic(res, tint = icon)
                        }
                        if (Ui.labels) {
                        Spacer(Modifier.height(if (material) 6.dp else 2.dp))
                        Text(TABS.first { it.first == key }.second, maxLines = 1, softWrap = false,
                            fontSize = if (keys.size > 4) 10.sp else 11.sp, letterSpacing = 0.sp, style = MaterialTheme.typography.labelSmall, color = if (material && on) cs.onSurface else tint,
                            fontWeight = if (material && on) androidx.compose.ui.text.font.FontWeight.Bold else null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UiSettings(vm: Vm, page: String) {
    var nick by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (page == "Вид") {
            Toggle("Анимации", Ui.anim) { Ui.anim = it; Ui.save() }
            Toggle("Чёрная тема (AMOLED)", Ui.amoled) { Ui.amoled = it; Ui.save() }
            Toggle("Кнопка «Добавить» над панелью", Ui.fab) { Ui.fab = it; Ui.save() }
            Toggle("Названия под обложкой", Ui.below) { Ui.below = it; Ui.save() }
            Toggle("Названия на обложках", Ui.titles) { Ui.titles = it; Ui.save() }
            Toggle("Оценки на обложках", Ui.badges) { Ui.badges = it; Ui.save() }
            Toggle("Material: мягкие скругления", Ui.round) { Ui.round = it; Ui.save() }
            Text("Размер текста: ×%.2f".format(Ui.font))
            Slider(Ui.font, { Ui.font = it }, valueRange = 0.85f..1.2f, steps = 6, onValueChangeFinished = { Ui.save() })
            Text("Качество обложек (ниже — быстрее)")
            Slider(Ui.quality, { Ui.quality = it }, valueRange = 0.6f..1.4f, steps = 3, onValueChangeFinished = { Ui.save() })
            Text("Скругление обложек")
            Slider(Ui.corner, { Ui.corner = it }, valueRange = 4f..32f, onValueChangeFinished = { Ui.save() })
            Text("Прозрачность стекла")
            Slider(Ui.tint, { Ui.tint = it }, valueRange = 0.4f..1.8f, onValueChangeFinished = { Ui.save() })
            Text("Блики на стекле")
            Slider(Ui.shine, { Ui.shine = it }, valueRange = 0f..1.6f, onValueChangeFinished = { Ui.save() })
            Text("Размытие стекла")
            Slider(Ui.blur, { Ui.blur = it }, valueRange = 4f..80f, onValueChangeFinished = { Ui.save() })
        val ctx = LocalContext.current
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) try {
                val f = java.io.File(ctx.filesDir, "wall_${System.currentTimeMillis()}.jpg")
                ctx.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                if (Ui.wall.isNotBlank()) java.io.File(Ui.wall).delete()
                Ui.wall = f.absolutePath; Ui.save()
            } catch (e: Exception) { vm.message = "Не удалось открыть картинку" }
        }
        Row {
            TextButton(onClick = { pick.launch("image/*") }) { Text("Свои обои") }
            if (Ui.wall.isNotBlank()) TextButton(onClick = { java.io.File(Ui.wall).delete(); Ui.wall = ""; Ui.save() }) { Text("Убрать") }
        }
        if (Ui.wall.isNotBlank()) {
            Text("Затемнение обоев")
            Slider(Ui.dim, { Ui.dim = it }, valueRange = 0f..0.9f, onValueChangeFinished = { Ui.save() })
        }
        }
        if (page == "Лента") {
            Toggle("Фильтры под поиском (вариант 2)", Ui.topFilters) { Ui.topFilters = it; Ui.save() }
            Toggle("Блок «Продолжить»", Ui.continueRow) { Ui.continueRow = it; Ui.save() }
            Toggle("Кнопка вида списка", Ui.viewBtn) { Ui.viewBtn = it; Ui.save() }
            Text("Скорость ленты: ×%.1f".format(Ui.speed))
            Slider(Ui.speed, { Ui.speed = it }, valueRange = 0.6f..2.5f, onValueChangeFinished = { Ui.save() })
        }
        if (page == "Панель") {
            Toggle("Подписи", Ui.labels) { Ui.labels = it; Ui.save() }
            Toggle("Вибрация", Ui.haptic) { Ui.haptic = it; Ui.save() }
            Toggle("Прятать при прокрутке", Ui.autoHide) { Ui.autoHide = it; Ui.save() }
            Toggle("Управление левой рукой", Ui.leftHand) { Ui.leftHand = it; Ui.save() }
            Text("Сила вибрации")
            val vibeContext = LocalContext.current
            Slider(Ui.vibe, { Ui.vibe = it }, valueRange = 0.4f..2.5f, onValueChangeFinished = { Ui.save(); vibrate(vibeContext, 20) })
            Text("Высота панели")
            Slider(Ui.barH, { Ui.barH = it }, valueRange = 50f..72f, onValueChangeFinished = { Ui.save() })
            Text("Вкладки")
            Ui.order.forEachIndexed { i, key ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(TABS.first { it.first == key }.second, Modifier.weight(1f))
                    TextButton(enabled = i > 0, onClick = {
                        Ui.order = Ui.order.toMutableList().also { java.util.Collections.swap(it, i, i - 1) }
                        Ui.save()
                    }) { Text("↑") }
                    Switch(key !in Ui.hidden, {
                        Ui.hidden = if (it) Ui.hidden - key else Ui.hidden + key
                        Ui.save()
                    }, enabled = key != "catalog")
                }
            }
        }
        if (page == "Карточка") {
            Toggle("Сессии пересмотра", Ui.sessions) { Ui.sessions = it; Ui.save() }
            Toggle("Переключатель частей франшизы", Ui.seasons) { Ui.seasons = it; Ui.save() }
            Toggle("Кнопка ▶ у связанных тайтлов", Ui.quickWatch) { Ui.quickWatch = it; Ui.save() }
            Text("Порядок блоков во вкладке «Смотреть»")
            val names = mapOf("sites" to "Где смотреть", "act" to "Трейлер и календарь", "rel" to "Сезоны", "dub" to "Озвучка", "fix" to "«Не тот тайтл?»")
            Ui.blocks.forEachIndexed { i, key ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(names[key] ?: key, Modifier.weight(1f))
                    TextButton(enabled = i > 0, onClick = {
                        Ui.blocks = Ui.blocks.toMutableList().also { java.util.Collections.swap(it, i, i - 1) }
                        Ui.save()
                    }) { Text("↑") }
                }
            }
            Toggle("Полоска действий внизу", Ui.detailBar) { Ui.detailBar = it; Ui.save() }
            listOf("rate" to "Моя оценка", "act" to "Трейлер, календарь, «Поделиться»", "rel" to "Сезоны и связанные").forEach { (k, l) ->
                Toggle(l, k !in Ui.off) { Ui.off = if (it) Ui.off - k else Ui.off + k; Ui.save() }
            }
        }
        if (page == "Импорт") {
        OutlinedTextField(nick, { nick = it }, label = { Text("Ник на Shikimori") }, singleLine = true)
        TextButton(enabled = nick.isNotBlank(), onClick = {
            scope.launch {
                val list = shikiList(nick)
                if (list.isEmpty()) vm.message = "Список не найден, пуст или закрыт"
                else {
                    val added = list.count { vm.add(it) }
                    vm.message = "Добавлено: $added из ${list.size}"
                    vm.enrichMissing()
                }
            }
        }) { Text("Импортировать список аниме") }
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(on, set)
    }
}

@Composable
fun CardActions(item: Item) {
    val ctx = LocalContext.current
    fun open(i: Intent) { try { ctx.startActivity(i) } catch (e: Exception) { } }
    fun web(u: String) = open(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u + android.net.Uri.encode(item.title))))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftChip("Трейлер", false, { web("https://www.youtube.com/results?search_query=" + if (Lang.en) "trailer+" else "трейлер+") })
        SoftChip("Кадры", false, { web(if (Lang.en) "https://www.google.com/search?tbm=isch&q=" else "https://yandex.ru/images/search?text=") })
        SoftChip("Напомнить в календаре", false, {
            open(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, "Посмотреть: " + item.title)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, System.currentTimeMillis() + 86400000L))
        })
        SoftChip("Поделиться", false, {
            val text = item.title + (item.year?.let { " ($it)" } ?: "")
            open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        })
    }
}
