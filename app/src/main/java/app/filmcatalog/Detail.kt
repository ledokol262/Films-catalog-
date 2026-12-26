@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun DetailScreen(vm: Vm, id: String, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val item = vm.items.firstOrNull { it.id == id }
    if (item == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    LaunchedEffect(id) { vm.loadDetails(id) }

    val ctx = LocalContext.current
    val tick = rememberTick(vm)
    val glass = LocalGlass.current
    var confirm by remember(id) { mutableStateOf(false) }
    var editing by remember(id) { mutableStateOf(false) }
    var relinking by remember(id) { mutableStateOf(false) }
    var viewing by remember(id) { mutableStateOf(false) }
    var addingLink by remember(id) { mutableStateOf(false) }
    var more by remember(id) { mutableStateOf(false) }
    var note by remember(id) { mutableStateOf(item.note) }
    LaunchedEffect(note) {
        if (note != item.note) {
            delay(700)
            vm.items.firstOrNull { it.id == id }?.let { vm.update(it.copy(note = note)) }
        }
    }
    val unit = unitLabel(item.type)
    val cls = when (item.type) {
        "movie", "tv", "anime" -> "video"
        "manga", "book" -> "read"
        else -> "all"
    }
    val sites = vm.sites.filter { siteMatches(it, item.type) }.sortedByDescending { it.name == Ui.defaults[item.type] }
    val links = parseLinks(item.links)

    fun go(u: String) {
        vm.markOpened(id)
        openUrl(ctx, vm.browserPkg, u)
    }

    fun setProgress(p: Int) {
        val t = item.episodes
        val np = if (t != null) p.coerceIn(0, t) else p.coerceAtLeast(0)
        val st = when {
            t != null && t > 0 && np >= t -> "done"
            np > 0 && item.status == "plan" -> "watching"
            else -> item.status
        }
        vm.update(item.copy(progress = np, status = st))
        if (np > item.progress) Diary.add(item.title + " — " + np)
    }

    var page by rememberSaveable(id) { mutableStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        // стеклянный фон: размытая обложка (настоящее размытие, Android 12+)
        if (glass > 0 && item.poster.isNotBlank()) {
            Img(item.poster, Modifier.fillMaxSize().blur(70.dp).alpha(0.28f))
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(300.dp).clickable { viewing = item.poster.isNotBlank() }) {
                if (item.backdrop.isNotBlank()) {
                    Img(item.backdrop, Modifier.fillMaxSize(), hi = true)
                } else if (item.poster.isNotBlank()) {
                    Img(item.poster, Modifier.fillMaxSize().blur(36.dp).alpha(0.9f))
                    Poster(item, Modifier.align(Alignment.Center).padding(vertical = 28.dp).fillMaxHeight().aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(18.dp)))
                } else {
                    Poster(item, Modifier.fillMaxSize())
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = if (glass > 0) 0.55f else 1f))))
                )
                Box(
                    Modifier.padding(12.dp).size(42.dp).clip(CircleShape).background(Color(0x99000000))
                        .pressable(onBack),
                    contentAlignment = Alignment.Center
                ) { Ic(R.drawable.ic_back, tint = Color.White) }
            }

            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.appear(0)) {
                    Text(
                        item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { tick(); vm.togglePin(id) }) {
                        Ic(
                            R.drawable.ic_pin,
                            tint = if (item.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { tick(); vm.toggleFav(id) }) {
                        Ic(R.drawable.ic_heart, tint = if (item.fav) Color(0xFFFF5C7A) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { editing = true }) {
                        Ic(R.drawable.ic_edit, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (item.alt.isNotBlank()) {
                    Text("Оригинал: " + item.alt, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                val line = listOfNotNull(
                    typeLabel(item.type),
                    kindLabel(item.kind).takeIf { item.type == "anime" || item.type == "manga" },
                    item.year?.toString(),
                    item.country.ifBlank { null },
                    item.seasons?.let { seasonsLabel(it) },
                    item.runtime?.let { "$it мин" },
                    item.score?.let { "★ %.1f".format(it) }
                ).joinToString(" · ")
                Text(line, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                if (item.genres.isNotBlank()) {
                    Text(
                        item.genres, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Column(Modifier.appear(40)) {
                    Spacer(Modifier.height(14.dp))
                    Chips(STATUS_PICK, item.status, pad = 0.dp) { s ->
                        tick()
                        vm.update(
                            item.copy(
                                status = s,
                                progress = if (s == "done") (item.episodes ?: item.progress) else item.progress
                            )
                        )
                    }
                    if (item.type != "other") {
                        Spacer(Modifier.height(12.dp))
                        val total = item.episodes
                        Row(
                            Modifier.fillMaxWidth().panel().padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoundBtn("−", { tick(); setProgress(item.progress - 1) }, enabled = item.progress > 0)
                            Text(
                                if (total != null) "$unit ${item.progress} из $total" else "$unit ${item.progress}",
                                modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                                fontWeight = FontWeight.SemiBold
                            )
                            RoundBtn(
                                "+", { tick(); setProgress(item.progress + 1) },
                                enabled = total == null || item.progress < total, primary = true
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SessionBlock(item)
                    FollowButton(item)
                    Spacer(Modifier.height(8.dp))
                    PageTabs(listOf("Смотреть", "Описание", "Моё"), page) { page = it }
                    if (page == 2 && "rate" !in Ui.off) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Моя оценка: " + (item.rating?.let { "%.0f".format(it) } ?: "нет"),
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..10).forEach { n ->
                            val cur = (item.rating ?: 0.0).toInt()
                            RatingDot(n, cur >= n) {
                                tick()
                                vm.update(item.copy(rating = if (cur == n) null else n.toDouble()))
                            }
                        }
                    }
                    }
                }

                if (page == 0) {
                    val bSites: @Composable () -> Unit = {
                Column(Modifier.appear(80)) {
                    Spacer(Modifier.height(16.dp))
                    if (sites.isNotEmpty()) {
                        SoftButton(
                            (if (cls == "read") "Читать: " else "Смотреть: ") + sites.first().name,
                            { tick(); go(vm.siteUrl(sites.first(), item)) },
                            Modifier.fillMaxWidth(), primary = true, icon = R.drawable.ic_play
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(if (cls == "read") "Где читать" else "Где смотреть", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sites.forEach { s -> SoftChip(s.name, false, { go(vm.siteUrl(s, item)) }) }
                    }
                    links.forEachIndexed { idx, (name, url) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { go(url) }, modifier = Modifier.weight(1f)) {
                                Ic(R.drawable.ic_link, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(name.ifBlank { url }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { vm.removeLink(id, idx) }) { Ic(R.drawable.ic_close_small) }
                        }
                    }
                    TextButton(onClick = { addingLink = true }) {
                        Ic(R.drawable.ic_add, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Своя ссылка")
                    }
                }
                    }
                    val bAct: @Composable () -> Unit = {
                Spacer(Modifier.height(10.dp))
                if ("act" !in Ui.off) CardActions(item)
                    }
                    val bRel: @Composable () -> Unit = {
                val rel = if ("rel" !in Ui.off) parseRelated(item.related) else emptyList()
                if (rel.isNotEmpty()) {
                    var peek by remember { mutableStateOf<Item?>(null) }
                    peek?.let { PreviewDialog(vm, it) { peek = null } }
                    Spacer(Modifier.height(12.dp))
                    Text("Сезоны и связанные тайтлы", fontWeight = FontWeight.SemiBold)
                    rel.forEach { r ->
                        val known = if (r.src.isBlank()) null else vm.items.firstOrNull { it.src == r.src }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).panel(RoundedCornerShape(14.dp))
                                .clickable(enabled = r.src.isNotBlank() || known != null) {
                                    tick()
                                    if (known != null) onOpen(known.id)
                                    else peek = Item(java.util.UUID.randomUUID().toString(), r.title, r.type, r.year,
                                        poster = r.poster, src = r.src, episodes = r.episodes, detailed = false)
                                }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier.size(40.dp, 60.dp).clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) { if (r.poster.isNotBlank()) Img(r.poster, Modifier.fillMaxSize()) }
                            Column(Modifier.weight(1f)) {
                                Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(
                                    listOfNotNull(
                                        if (r.relation == "Адаптация" || r.relation == "Adaptation") {
                                            if (r.type == "manga") "Первоисточник (манга)"
                                            else if (item.type == "manga") "Аниме по этой манге" else "Адаптация"
                                        } else r.relation, r.year?.toString(), r.episodes?.let { "$it эп." }).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val quick = primarySite(vm.sites, r.type)
                            val qctx = androidx.compose.ui.platform.LocalContext.current
                            if (Ui.quickWatch && quick != null) SoftChip("▶", false, {
                                tick()
                                openUrl(qctx, vm.browserPkg, vm.siteUrl(quick, Item("tmp", r.title, r.type, r.year)))
                            }, Modifier.padding(end = 6.dp))
                            if (r.src.isNotBlank()) {
                                SoftChip(
                                    if (known != null) "Открыть" else "Карточка", known != null,
                                    {
                                        tick()
                                        if (known != null) onOpen(known.id)
                                        else peek = Item(java.util.UUID.randomUUID().toString(), r.title, r.type, r.year,
                                            poster = r.poster, src = r.src, episodes = r.episodes, detailed = false)
                                    }
                                )
                            }
                        }
                    }
                }
                    }
                    val bDub: @Composable () -> Unit = {
                if (cls == "video") {
                    Spacer(Modifier.height(12.dp))
                    Text("Озвучка", fontWeight = FontWeight.SemiBold)
                    if (item.dub.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(item.dub, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    SoftButton(
                        if (item.dub.isBlank()) "Подобрать лучшую озвучку" else "Обновить подборку",
                        { vm.suggestDub(id) }
                    )
                }
                    }
                    val bFix: @Composable () -> Unit = {
                    Spacer(Modifier.height(12.dp))
                    SoftButton("Не тот тайтл?", { relinking = true }, icon = R.drawable.ic_search)
                    }
                    if ("rel" !in Ui.off && Ui.seasons) SeasonSwitcher(vm, item, onOpen)
                    Ui.blocks.forEach { k ->
                        androidx.compose.runtime.key(k) {
                            when (k) {
                                "sites" -> bSites()
                                "act" -> bAct()
                                "rel" -> bRel()
                                "dub" -> bDub()
                                else -> bFix()
                            }
                        }
                    }
                }
                if (page == 1) {
                if (item.overview.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text("Описание", fontWeight = FontWeight.SemiBold)
                    Text(
                        item.overview, style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (more) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis
                    )
                    if (item.overview.length > 280) {
                        TextButton(onClick = { more = !more }) { Text(if (more) "Свернуть" else "Читать далее") }
                    }
                }
                if (item.cast.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(if (item.type == "book" || item.type == "manga") "Авторы" else "В ролях", fontWeight = FontWeight.SemiBold)
                    Text(item.cast, style = MaterialTheme.typography.bodyMedium)
                }
                if (item.trailer.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    SoftButton("Трейлер", { openUrl(ctx, vm.browserPkg, item.trailer) }, icon = R.drawable.ic_play)
                }
                }
                if (page == 2) {
                Spacer(Modifier.height(12.dp))
                if (item.type == "book") {
                    OutlinedTextField(
                        value = item.episodes?.toString() ?: "",
                        onValueChange = { v -> vm.update(item.copy(episodes = v.filter { it.isDigit() }.take(5).toIntOrNull())) },
                        label = { Text("Всего страниц в книге") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    val all = item.episodes
                    if (all != null && all > 0) Text("Прочитано: ${(item.progress * 100 / all).coerceIn(0, 100)}%")
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Моя заметка") }, minLines = 2,
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Обновить", { vm.loadDetails(id, true) }, icon = R.drawable.ic_refresh)
                }
                TextButton(onClick = {
                    if (confirm) {
                        vm.remove(id)
                        onBack()
                    } else confirm = true
                }) {
                    Text(if (confirm) "Точно удалить?" else "Удалить карточку", color = MaterialTheme.colorScheme.error)
                }
                }
                Spacer(Modifier.height(96.dp))
            }
        }
    }

    if (viewing) PosterViewer(item) { viewing = false }
    if (editing) EditDialog(vm, item) { editing = false }
    if (relinking) RelinkDialog(vm, item) { relinking = false }
    if (addingLink) {
        LinkDialog(
            onAdd = { n, u -> vm.addLink(id, n, u) },
            onClose = { addingLink = false }
        )
    }
}

@Composable
fun EditDialog(vm: Vm, item: Item, onClose: () -> Unit) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var poster by remember(item.id) { mutableStateOf("") }
    var relink by remember(item.id) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Изменить карточку") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Название") }, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = poster, onValueChange = { poster = it },
                    label = { Text("Ссылка на картинку (необязательно)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = relink, onCheckedChange = { relink = it })
                    Text("Заново подобрать данные по этому названию", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.rename(item.id, title, poster, relink)
                onClose()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }
    )
}

// Ручной выбор правильного варианта, если приложение подобрало не тот тайтл
@Composable
fun RelinkDialog(vm: Vm, item: Item, onClose: () -> Unit) {
    var q by remember { mutableStateOf(item.title) }
    var type by remember { mutableStateOf(item.type) }
    var results by remember { mutableStateOf<List<Item>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q, type) {
        if (q.trim().length < 2) return@LaunchedEffect
        delay(400)
        loading = true
        err = null
        try {
            results = Api.search(q.trim(), type, vm.tmdbKey)
            if (results.isEmpty()) err = "Ничего не найдено"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            results = emptyList()
            err = e.message ?: "Ошибка сети"
        }
        loading = false
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Выберите правильный тайтл") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chips(TYPE_PICK, type, pad = 0.dp) { type = it }
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    label = { Text("Название для поиска") }, modifier = Modifier.fillMaxWidth()
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                results.forEach { r ->
                    ItemRow(r, onClick = { vm.applyRelink(item.id, r); onClose() }) {
                        Text(kindLabel(r.kind) ?: "", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } }
    )
}

@Composable
fun LinkDialog(onAdd: (String, String) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Своя ссылка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Название сайта") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Ссылка") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (url.isNotBlank()) onAdd(name, url)
                onClose()
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }
    )
}
