@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
private fun DiscoverCard(r: Item, width: androidx.compose.ui.unit.Dp?, onClick: () -> Unit) {
    val m = if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()
    Column(m.pressable(onClick)) {
        PosterCard(r, small = true)
        val d = if (r.date.isNotBlank()) fmtDate(r.date) else (r.year?.toString() ?: "")
        if (d.isNotBlank()) {
            Text(
                d, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }
    }
}

@Composable
fun DiscoverScreen(vm: Vm, state: LazyListState) {
    var preview by remember { mutableStateOf<Item?>(null) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(vm.discoverCat, vm.tmdbKey) { vm.loadDiscover(vm.discoverCat, false) }
    val sections = vm.discover[vm.discoverCat]
    val sortNames = listOf(
        "pop" to "Популярные", "rating" to "По рейтингу", "new" to "Сначала новые",
        "soon" to "Ближайшие даты", "title" to "А–Я"
    )
    val today = remember { LocalDate.now().toString() }

    fun prep(list: List<Item>): List<Item> {
        val l = list.filter { (!vm.discoverHideAdded || !vm.has(it)) && (it.score ?: 0.0) >= vm.discoverMin }
        return when (vm.discoverSort) {
            "rating" -> l.sortedByDescending { it.score ?: -1.0 }
            "new" -> l.sortedByDescending { it.date.ifBlank { "0" } }
            "soon" -> {
                val up = l.filter { it.date.isNotBlank() && it.date >= today }.sortedBy { it.date }
                if (up.isNotEmpty()) up else l.sortedBy { it.date.ifBlank { "9999" } }
            }
            "title" -> l.sortedBy { it.title.lowercase() }
            else -> l
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppBar(
            title = { Text("Новинки", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { vm.loadDiscover(vm.discoverCat, true) }) { Ic(R.drawable.ic_refresh) }
            }
        )
        Chips(
            listOf("movie" to "Фильмы", "tv" to "Сериалы", "anime" to "Аниме", "manga" to "Манга"),
            vm.discoverCat
        ) { vm.discoverCat = it }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DropChip("Сорт: " + (sortNames.firstOrNull { it.first == vm.discoverSort }?.second ?: ""), sortNames) {
                vm.discoverSort = it
            }
            DropChip(
                if (vm.discoverMin == 0) "Оценка" else "Оценка от ${vm.discoverMin}",
                listOf("0" to "Любая", "6" to "От 6", "7" to "От 7", "8" to "От 8")
            ) { vm.discoverMin = it.toInt() }
            SoftChip(if (vm.discoverGrid) "Вид: сетка" else "Вид: ленты", vm.discoverGrid, { vm.discoverGrid = !vm.discoverGrid })
            SoftChip("Без добавленных", vm.discoverHideAdded, { vm.discoverHideAdded = !vm.discoverHideAdded })
        }
        if (vm.discoverLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(12.dp, 6.dp))
        vm.discoverErr?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
        PullBox({
            vm.loadDiscover(vm.discoverCat, true)
            kotlinx.coroutines.delay(200)
            while (vm.discoverLoading) kotlinx.coroutines.delay(150)
        }, Modifier.weight(1f)) {
        if (vm.discoverGrid) {
            val merged = prep((sections ?: emptyList()).flatMap { it.second }.distinctBy { it.src.ifBlank { it.id } })
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(112.dp),
                contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                flingBehavior = feedFling(),
                modifier = Modifier.fillMaxSize()
            ) {
                items(merged, key = { it.id }) { r -> DiscoverCard(r, null) { preview = r } }
            }
        } else {
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                flingBehavior = feedFling(),
                modifier = Modifier.fillMaxSize()
            ) {
                sections?.firstOrNull()?.second?.let { prep(it).firstOrNull() }?.let { top ->
                    item(key = "hero") {
                        Box(Modifier.padding(horizontal = 12.dp)) {
                            androidx.compose.foundation.layout.BoxWithConstraints {
                                HeroCard(top, maxWidth, { preview = top })
                            }
                        }
                    }
                }
                sections?.forEach { (title, list) ->
                    val shown = prep(list)
                    if (shown.isNotEmpty()) {
                        item(key = vm.discoverCat + ":" + title) {
                            Column {
                                Text(
                                    title + "  ·  " + shown.size,
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(shown, key = { it.id }) { r -> DiscoverCard(r, 124.dp) { preview = r } }
                                }
                            }
                        }
                    }
                }
                if (sections == null && !vm.discoverLoading && vm.discoverErr == null) {
                    item { Text("Загружаю…", modifier = Modifier.padding(12.dp)) }
                }
            }
        }
        }
    }
    val p = preview
    if (p != null) PreviewDialog(vm, p) { preview = null }
}
