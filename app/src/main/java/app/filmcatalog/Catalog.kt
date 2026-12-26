@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.filmcatalog

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val GROUP_OPTIONS = listOf(
    "none" to "Без группировки", "year" to "По году", "country" to "По стране", "type" to "По категории",
    "genre" to "По жанру", "status" to "По статусу", "episodes" to "По числу серий", "seasons" to "По числу сезонов"
)

private val VIEW_MODES = listOf("grid", "grid_s", "list", "compact")

private fun groupInfo(i: Item, mode: String): Pair<String, Int> = when (mode) {
    "year" -> (i.year?.toString() ?: "Без года") to (-(i.year ?: -9999))
    "country" -> (i.country.ifBlank { "Не указана" }) to (if (i.country.isBlank()) 1 else 0)
    "type" -> typeLabel(i.type) to 0
    "genre" -> (i.genres.split(", ").firstOrNull { it.isNotBlank() } ?: "Без жанра") to 0
    "status" -> statusName(i.status) to listOf("watching", "plan", "done").indexOf(i.status)
    "episodes" -> {
        val e = i.episodes
        when {
            e == null || e <= 0 -> "Число серий неизвестно" to 9
            e <= 12 -> "До 12 серий" to 0
            e <= 26 -> "13–26 серий" to 1
            e <= 100 -> "27–100 серий" to 2
            else -> "Более 100 серий" to 3
        }
    }
    "seasons" -> {
        val s = i.seasons
        if (s == null) "Число сезонов неизвестно" to 99 else seasonsLabel(s) to s
    }
    else -> "" to 0
}

private fun groupItems(list: List<Item>, mode: String): List<Pair<String, List<Item>>> =
    list.groupBy { groupInfo(it, mode).first }.entries
        .sortedWith(compareBy({ groupInfo(it.value.first(), mode).second }, { it.key }))
        .map { it.key to it.value }

@Composable
private fun Cell(vm: Vm, item: Item, onOpen: (String) -> Unit, delayMs: Int = 0) {
    Quick(vm, item, { onOpen(item.id) }, Modifier) {
        when (vm.viewMode) {
            "list" -> ListRow(item) { vm.bump(item.id) }
            "compact" -> CompactRow(item)
            else -> PosterCard(item, vm.viewMode == "grid_s", vm.showBadges)
        }
    }
}

@Composable
fun CatalogScreen(
    vm: Vm,
    grid: LazyGridState,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    onStats: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }

    val list by remember {
        derivedStateOf {
            val needle = vm.fQ.trim()
            vm.items.filter {
                it.status != "inbox" &&
                    (vm.fType == "all" || it.type == vm.fType) &&
                    (vm.fStatus == "all" || (vm.fStatus == "fav" && it.fav) || (vm.fStatus == "pin" && it.pinned) || it.status == vm.fStatus) &&
                    (vm.fGenre.isEmpty() || it.genres.contains(vm.fGenre)) &&
                    (vm.fCountry.isEmpty() || it.country == vm.fCountry) &&
                    (needle.isEmpty() || matches(it, needle) ||
                        it.overview.contains(needle, true))
            }.sortedWith(compareByDescending<Item> { it.added }.thenBy { it.id }).let { l ->
                (when (vm.fSort) {
                    "title" -> l.sortedBy { it.title.lowercase() }
                    "rating" -> l.sortedByDescending { it.rating ?: it.score ?: -1.0 }
                    "year" -> l.sortedByDescending { it.year ?: 0 }
                    else -> l.sortedByDescending { it.added }
                }).sortedByDescending { it.pinned }
            }
        }
    }
    val groups by remember {
        derivedStateOf { if (vm.fGroup == "none") emptyList() else groupItems(list, vm.fGroup) }
    }
    val genres by remember {
        derivedStateOf {
            vm.items.filter { it.status != "inbox" }.flatMap { it.genres.split(", ") }
                .filter { it.isNotBlank() }.distinct().sorted()
        }
    }
    val countries by remember {
        derivedStateOf {
            vm.items.filter { it.status != "inbox" }.map { it.country }.filter { it.isNotBlank() }.distinct().sorted()
        }
    }
    val watching by remember {
        derivedStateOf {
            vm.items.filter { it.status == "watching" }.sortedByDescending { it.added }.take(12)
        }
    }
    val total = vm.items.count { it.status != "inbox" }
    val sortNames = listOf("added" to "Новые", "title" to "А–Я", "rating" to "Оценка", "year" to "Год")
    val noFilters = vm.fGroup == "none" && vm.fType == "all" && vm.fStatus == "all" &&
        vm.fQ.isBlank() && vm.fGenre.isEmpty() && vm.fCountry.isEmpty()
    val compact = vm.viewMode == "compact"
    val cells = when (vm.viewMode) {
        "grid_s" -> GridCells.Adaptive(104.dp)
        "list", "compact" -> GridCells.Fixed(1)
        else -> GridCells.Adaptive(vm.cardSize.dp)
    }
    val viewIcon = when (vm.viewMode) {
        "grid" -> R.drawable.ic_grid
        "grid_s" -> R.drawable.ic_grid_small
        "list" -> R.drawable.ic_list
        else -> R.drawable.ic_compact
    }

    Column(Modifier.fillMaxSize()) {
        AppBar(
            title = {
                Column {
                    Text("Каталог", fontWeight = FontWeight.ExtraBold)
                    val watchingNow = vm.items.count { it.status == "watching" }
                    Text(
                        if (noFilters) "${vm.items.size} в коллекции · $watchingNow в процессе" else "Найдено: ${list.size} из $total",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            actions = {
                if (Ui.viewBtn) IconButton(onClick = {
                    vm.viewMode = VIEW_MODES[(VIEW_MODES.indexOf(vm.viewMode) + 1) % VIEW_MODES.size]
                    vm.savePrefs()
                }) { Ic(viewIcon) }
                Box {
                    IconButton(onClick = { menu = true }) { Ic(R.drawable.ic_add) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Своя карточка") }, leadingIcon = { Ic(R.drawable.ic_add) },
                            onClick = { menu = false; vm.showAdd = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Список из заметок") }, leadingIcon = { Ic(R.drawable.ic_list) },
                            onClick = { menu = false; vm.incoming = "" }
                        )
                        DropdownMenuItem(
                            text = { Text("Случайный тайтл") }, leadingIcon = { Ic(R.drawable.ic_dice) },
                            onClick = {
                                menu = false
                                val pool = list.filter { it.status == "plan" }.ifEmpty { list }
                                if (pool.isEmpty()) vm.message = "Каталог пуст" else onOpen(pool.random().id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Статистика") }, leadingIcon = { Ic(R.drawable.ic_stats) },
                            onClick = { menu = false; onStats() }
                        )
                    }
                }
                IconButton(onClick = onSettings) { Ic(R.drawable.ic_settings) }
            }
        )
        Row(
            Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = vm.fQ, onValueChange = { vm.fQ = it },
                placeholder = { Text("Поиск по каталогу") },
                trailingIcon = { if (vm.fQ.isNotEmpty()) IconButton(onClick = { vm.fQ = "" }) { Ic(R.drawable.ic_close_small) } },
                singleLine = true,
                shape = RoundedCornerShape(LocalDesign.current.radius),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent),
                modifier = Modifier.weight(1f).panel(RoundedCornerShape(LocalDesign.current.radius))
            )
            FilterButton(
                vm.fStatus != "all" || vm.fGroup != "none" || vm.fGenre.isNotEmpty() || vm.fCountry.isNotEmpty()
            ) { vm.showFilters = !vm.showFilters }
        }
        Spacer(Modifier.height(6.dp))
        Chips(TYPE_FILTER, vm.fType) { vm.fType = it }
        if (vm.showFilters) FilterSheet({ vm.showFilters = false }, {
            vm.fStatus = "all"; vm.fGroup = "none"; vm.fGenre = ""; vm.fCountry = ""; vm.fSort = "added"
        }) {
            Chips(STATUS_FILTER, vm.fStatus) { vm.fStatus = it }
            androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DropChip(
                    if (vm.fGroup == "none") "Группа" else (GROUP_OPTIONS.firstOrNull { it.first == vm.fGroup }?.second ?: "Группа"),
                    GROUP_OPTIONS
                ) { vm.fGroup = it }
                DropChip(
                    if (vm.fGenre.isEmpty()) "Жанр" else vm.fGenre,
                    listOf("" to "Все жанры") + genres.map { it to it }
                ) { vm.fGenre = it }
                DropChip(
                    if (vm.fCountry.isEmpty()) "Страна" else vm.fCountry,
                    listOf("" to "Все страны") + countries.map { it to it }
                ) { vm.fCountry = it }
                DropChip("Сорт: " + (sortNames.firstOrNull { it.first == vm.fSort }?.second ?: ""), sortNames) { vm.fSort = it }
            }
            Text("Показано: ${list.size} из $total", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (vm.busy > 0) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
        }
        if (list.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (total == 0) "Каталог пуст" else "Ничего не найдено",
                    style = MaterialTheme.typography.titleMedium
                )
                if (total == 0) {
                    Text(
                        "Найдите, что посмотреть, или вставьте список из заметок.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Button(onClick = onSearch) { Text("Найти что посмотреть") }
                }
            }
        } else {
            val pctx = androidx.compose.ui.platform.LocalContext.current
            LaunchedEffect(list, grid) {
                androidx.compose.runtime.snapshotFlow { grid.firstVisibleItemIndex }.collect { first ->
                    prefetch(pctx, list.drop(first).take(36).map { it.poster })
                }
            }
            PullBox({ vm.refreshFeed() }, Modifier.weight(1f).topFade().tapToClose(vm.showFilters && Ui.topFilters) { vm.showFilters = false }) {
            LazyVerticalGrid(
                flingBehavior = feedFling(),
                state = grid,
                columns = cells,
                contentPadding = PaddingValues(12.dp, 18.dp, 12.dp, 120.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (Ui.continueRow && noFilters && watching.isNotEmpty()) {
                    item(key = "continue", span = { GridItemSpan(maxLineSpan) }, contentType = "continue") {
                        Column {
                            Text(
                                "Продолжить", style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                            ) {
                                items(watching, key = { it.id }) { w -> ContinueHero(vm, w) { onOpen(w.id) } }
                            }
                        }
                    }
                }
                if (vm.fGroup == "none") {
                    itemsIndexed(list, key = { _, it -> it.id }, contentType = { _, _ -> vm.viewMode }) { i, item ->
                        Cell(vm, item, onOpen, (i % 9) * 28)
                    }
                } else {
                    groups.forEach { (label, g) ->
                        item(key = "h:$label", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                            Text(
                                "$label · ${g.size}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        itemsIndexed(g, key = { _, it -> it.id }, contentType = { _, _ -> vm.viewMode }) { i, item ->
                            Cell(vm, item, onOpen, (i % 9) * 28)
                        }
                    }
                }
            }
            }
        }
    }
}
