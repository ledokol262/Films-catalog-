@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)

package app.filmcatalog

import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun Root(vm: Vm, act: Actions) {
    var tab by rememberSaveable { mutableStateOf(vm.startTab) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var stats by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val inboxN by remember { derivedStateOf { vm.items.count { it.status == "inbox" } } }
    val d = LocalDesign.current
    val tick = rememberTick(vm)
    val bar = remember { BarScroll() }
    val barScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { YummySync.pull(vm, false) }
    val cardsContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(vm.busy == 0) { Localize.run(vm, cardsContext.applicationContext) }

    // состояния прокрутки живут здесь, поэтому не сбрасываются при смене вкладок
    val gridState: LazyGridState = rememberLazyGridState()
    val searchState: LazyListState = rememberLazyListState()
    val inboxState: LazyListState = rememberLazyListState()
    val discoverState: LazyListState = rememberLazyListState()

    fun open(id: String) {
        vm.navStack.add(id)
    }

    fun back() {
        if (vm.navStack.isNotEmpty()) vm.navStack.removeAt(vm.navStack.lastIndex)
    }

    BackHandler(vm.navStack.isNotEmpty() || settings || stats) {
        when {
            vm.navStack.isNotEmpty() -> back()
            settings -> settings = false
            else -> stats = false
        }
    }
    LaunchedEffect(vm.message) {
        val m = vm.message
        if (m != null) {
            snack.showSnackbar(tr(m))
            vm.message = null
        }
    }
    // фоновая догрузка обложек и данных, пока приложение открыто
    LaunchedEffect(Unit) {
        while (true) {
            delay(60000)
            vm.enrichMissing()
        }
    }

    val screenKey = vm.navStack.lastOrNull()?.let { "d:$it" } ?: if (settings) "settings" else if (stats) "stats" else "main"

    Box(Modifier.fillMaxSize()) {
        AppBackground(LocalGlass.current)
        Surface(
            Modifier.fillMaxSize(),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = screenKey,
                    transitionSpec = {
                        val slide = spring<IntOffset>(d.damping, d.stiffness)
                        if (targetState != "main") {
                            (slideInHorizontally(slide) { it / 3 } + fadeIn(tween(220))) togetherWith
                                (fadeOut(tween(160)) + scaleOut(targetScale = 0.96f))
                        } else {
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith
                                (slideOutHorizontally(tween(240)) { it / 3 } + fadeOut(tween(200)))
                        }
                    },
                    label = "screen"
                ) { k ->
                    when {
                        k.startsWith("d:") -> androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                            val glassSource = remember { Backdrop() }
                            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().backdropSource(glassSource)) {
                                DetailScreen(vm, k.substring(2), onOpen = { open(it) }) { back() }
                            }
                            if (Ui.detailBar) androidx.compose.foundation.layout.Box(Modifier.align(if (Ui.leftHand) androidx.compose.ui.Alignment.BottomStart else androidx.compose.ui.Alignment.BottomEnd)) {
                                DetailDock(vm, k.substring(2), glassSource)
                            }
                        }
                        k == "settings" -> SettingsScreen(vm, act) { settings = false }
                        k == "stats" -> StatsScreen(vm) { stats = false }
                        else -> Scaffold(
                            containerColor = Color.Transparent,
                            floatingActionButton = {
                                androidx.compose.foundation.layout.Box(
                                    if (Ui.leftHand) Modifier.fillMaxWidth().padding(start = 32.dp) else Modifier,
                                    contentAlignment = androidx.compose.ui.Alignment.CenterStart
                                ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    Ui.fab && tab == "catalog" && !gridState.isScrollInProgress,
                                    enter = scaleIn(initialScale = 0.6f) + fadeIn(), exit = scaleOut(targetScale = 0.6f) + fadeOut()
                                ) {
                                    if (vm.design == "material") ExtendedFloatingActionButton(onClick = { vm.showAdd = true }) { Text("＋ Добавить") }
                                    else GlassAdd { vm.showAdd = true }
                                }
                                }
                            },
                            bottomBar = {
                                BottomBar(tab, inboxN, bar.visible) {
                                    tick()
                                    // повторное нажатие на «Каталог» — наверх
                                    if (it == tab && it == "catalog") barScope.launch { gridState.animateScrollToItem(0) }
                                    tab = it
                                    bar.visible = true
                                }
                            }
                        ) { pad ->
                            Box(Modifier.padding(top = pad.calculateTopPadding()).nestedScroll(bar.conn).backdropSource(AppBackdrop)) {
                                AnimatedContent(
                                    targetState = tab,
                                    transitionSpec = {
                                        val dir = if (Ui.order.indexOf(targetState) >= Ui.order.indexOf(initialState)) 1 else -1
                                        val move = tween<IntOffset>(360, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                                        (slideInHorizontally(move) { dir * it / 5 } + fadeIn(tween(300)) + scaleIn(tween(360), initialScale = 0.96f)) togetherWith
                                            (slideOutHorizontally(move) { -dir * it / 5 } + fadeOut(tween(160)))
                                    },
                                    label = "tab"
                                ) { t ->
                                    when (t) {
                                        "search" -> SearchScreen(vm, searchState)
                                        "plan" -> PlanScreen(vm) { open(it) }
                                        "discover" -> DiscoverScreen(vm, discoverState)
                                        "inbox" -> InboxScreen(vm, act, inboxState) { open(it) }
                                        else -> CatalogScreen(
                                            vm, gridState,
                                            onOpen = { open(it) },
                                            onSettings = { settings = true },
                                            onSearch = { tab = "search" },
                                            onStats = { stats = true }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
                vm.incoming?.let { ImportDialog(vm, act, it) }
                if (vm.showAdd) AddDialog(vm)

                // «Вы смотрели?» после возвращения из браузера
                val w = vm.watchPrompt?.let { id -> vm.items.firstOrNull { it.id == id } }
                if (w != null) {
                    val single = w.type == "movie" || w.type == "other"
                    AlertDialog(
                        onDismissRequest = { vm.watchPrompt = null },
                        title = { Text("Вы смотрели «${w.title}»?") },
                        text = {
                            Text(
                                if (single) "Отметить как просмотренный?"
                                else "Отметить «${unitLabel(w.type).lowercase()} ${w.progress + 1}» как просмотренную?"
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                if (single) vm.setStatus(w.id, "done") else vm.bump(w.id)
                                vm.watchPrompt = null
                            }) { Text(if (single) "Просмотрен" else "Да, +1") }
                        },
                        dismissButton = {
                            Row {
                                if (!single) {
                                    TextButton(onClick = { vm.setStatus(w.id, "done"); vm.watchPrompt = null }) { Text("Завершено") }
                                }
                                TextButton(onClick = { vm.watchPrompt = null }) { Text("Нет") }
                            }
                        }
                    )
                }

                // ссылка из браузера через «Поделиться»
                val sh = vm.shared
                if (sh != null) {
                    var epText by remember(sh) { mutableStateOf(sh.episode?.toString() ?: "") }
                    AlertDialog(
                        onDismissRequest = { vm.shared = null },
                        title = { Text(if (sh.id != null) "Отметить просмотр" else "Какой тайтл смотрели?") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (sh.id != null) {
                                    Text("«" + sh.title + "»")
                                } else {
                                    Text("Не нашёл тайтл в ссылке. Выберите из тех, что вы смотрите:")
                                    vm.items.filter { it.status == "watching" }.take(6).forEach { w2 ->
                                        TextButton(onClick = {
                                            vm.applyShared(w2.id, epText.toIntOrNull(), sh.url)
                                            vm.shared = null
                                        }) { Text(w2.title) }
                                    }
                                }
                                OutlinedTextField(
                                    value = epText, onValueChange = { epText = it.filter { c -> c.isDigit() }.take(4) },
                                    label = { Text("Номер серии (пусто: +1)") }, singleLine = true
                                )
                            }
                        },
                        confirmButton = {
                            val sid = sh.id
                            if (sid != null) {
                                TextButton(onClick = {
                                    vm.applyShared(sid, epText.toIntOrNull(), sh.url)
                                    vm.shared = null
                                }) { Text("Отметить") }
                            }
                        },
                        dismissButton = { TextButton(onClick = { vm.shared = null }) { Text("Закрыть") } }
                    )
                }
            }
        }
    }
}

