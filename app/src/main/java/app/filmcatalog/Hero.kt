@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.filmcatalog

import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Большая карточка: кадр, название, прогресс и быстрые действия
@Composable
fun HeroCard(item: Item, width: Dp, onOpen: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val shape = RoundedCornerShape(LocalDesign.current.radius + 4.dp)
    Box(Modifier.width(width).height(172.dp).clip(shape).clickable(onClick = onOpen)) {
        if (item.backdrop.isNotBlank()) Img(item.backdrop, Modifier.fillMaxSize()) else Poster(item, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xE6000000)))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp)) {
            Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val total = item.episodes
            if (item.status == "watching" && total != null && total > 0) {
                Text("Серия ${item.progress} из $total", color = Color(0xCCFFFFFF), style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(
                    progress = { (item.progress.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp).clip(CircleShape),
                    trackColor = Color(0x40FFFFFF)
                )
            }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    }
}

@Composable
fun ContinueHero(vm: Vm, item: Item, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    HeroCard(item, 300.dp, onOpen) {
        val site = primarySite(vm.sites, item.type)
        if (site != null) Button(onClick = {
            vm.markOpened(item.id)
            openUrl(ctx, vm.browserPkg, vm.siteUrl(site, item))
        }) { Text("▶ Смотреть") }
        if (item.type != "movie" && item.type != "other") FilledTonalButton(onClick = { vm.bump(item.id) }) { Text("+1") }
    }
}

// Кнопка фильтров: три полоски, подсвечивается, когда что-то выбрано
@Composable
fun FilterButton(active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.size(56.dp).clip(CircleShape).panel(CircleShape)
            .background(if (active) cs.primary else Color.Transparent).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        listOf(22, 15, 8).forEach {
            Box(Modifier.size(it.dp, 2.5.dp).background(if (active) cs.onPrimary else cs.onSurface, CircleShape))
        }
    }
}

@Composable
fun FilterSheet(onClose: () -> Unit, onReset: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Фильтры", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = onReset) { Text("Сбросить") }
        }
        content()
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp)) { Text("Готово") }
    }
    if (Ui.topFilters) {
        // вариант 2: панель прямо под поиском, тянуться вниз не нужно
        androidx.activity.compose.BackHandler(onBack = onClose)
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().panel().padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = body
        )
    } else ModalBottomSheet(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f), onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = body
        )
    }
}

// Нижняя полоска действий: сворачивается в круглую кнопку и обратно
@Composable
fun DetailDock(vm: Vm, id: String, backdrop: Backdrop) {
    val item = vm.items.firstOrNull { it.id == id } ?: return
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val site = primarySite(vm.sites, item.type)
    val series = item.type != "movie" && item.type != "other"
    val read = item.type == "book" || item.type == "manga"
    if (site == null && !series) return
    AnimatedContent(
        Ui.barCollapsed, contentAlignment = Alignment.BottomEnd, label = "dock",
        transitionSpec = { (scaleIn(initialScale = 0.7f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.7f) + fadeOut()) }
    ) { collapsed ->
        if (collapsed) Box(
            Modifier.navigationBarsPadding().padding(18.dp).size(62.dp).liquidGlass(backdrop, CircleShape)
                .background(cs.primary.copy(alpha = 0.88f)).clickable { Ui.barCollapsed = false; Ui.save() },
            contentAlignment = Alignment.Center
        ) { Text(if (read) "📖" else "▶", color = cs.onPrimary, style = MaterialTheme.typography.titleLarge) }
        else Row(
            Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
                .liquidGlass(backdrop, RoundedCornerShape(30.dp)).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (series) FilledTonalButton(onClick = { vm.bump(item.id, -1) }) { Text("−1") }
            if (series) FilledTonalButton(onClick = { vm.bump(item.id) }) { Text("+1") }
            if (item.type == "book" || item.type == "manga") FilledTonalButton(onClick = { vm.bump(item.id, 10) }) { Text("+10") }
            if (site != null) Button(onClick = {
                vm.markOpened(item.id)
                openUrl(ctx, vm.browserPkg, vm.siteUrl(site, item))
            }, modifier = Modifier.weight(1f)) { Text(if (read) "Читать" else "▶ Смотреть", maxLines = 1) }
            else Spacer(Modifier.weight(1f))
            TextButton(onClick = { Ui.barCollapsed = true; Ui.save() }) { Text("✕") }
        }
    }
}

// Картинка на весь экран: щипок увеличивает, касание закрывает
@Composable
fun PosterViewer(item: Item, onClose: () -> Unit) {
    var zoom by remember { mutableStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    var frame by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xF2000000))
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }, onDoubleTap = { zoom = if (zoom > 1f) 1f else 2.5f; move = Offset.Zero }) }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, z, _ ->
                        zoom = (zoom * z).coerceIn(1f, 5f)
                        move = if (zoom == 1f) Offset.Zero else move + pan
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val url = if (frame) item.backdrop else item.poster
            Img(url, Modifier.fillMaxSize().padding(8.dp).graphicsLayer {
                scaleX = zoom; scaleY = zoom; translationX = move.x; translationY = move.y
            }, ContentScale.Fit, hi = true)
            if (item.backdrop.isNotBlank() && item.poster.isNotBlank()) FilledTonalButton(
                onClick = { frame = !frame; zoom = 1f; move = Offset.Zero },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
            ) { Text(if (frame) "Постер" else "Кадр") }
        }
    }
}
