@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.filmcatalog

import coil.imageLoader
import androidx.compose.ui.draw.shadow
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay

val TYPE_FILTER = listOf(
    "all" to "Все", "movie" to "Фильмы", "tv" to "Сериалы", "anime" to "Аниме",
    "manga" to "Манга", "book" to "Книги", "other" to "Другое"
)
val TYPE_PICK = TYPE_FILTER.drop(1)
val STATUS_PICK = listOf("plan" to "Хочу", "watching" to "В процессе", "done" to "Завершено")
val STATUS_FILTER = listOf("all" to "Любой статус", "pin" to "📌 Закреплённые", "fav" to "♥ Избранное") + STATUS_PICK

// Открывает ссылку в выбранном браузере (по умолчанию Brave); если его нет, в системном
fun openUrl(ctx: Context, pkg: String, url: String) {
    val u = if (url.startsWith("http")) url else "https://$url"
    val parsed = Uri.parse(u)
    val wanted = if (parsed.host == "yummyani.me" && parsed.path == "/catalog") parsed.getQueryParameter("q") else null
    if (wanted != null) {
        openYummy(ctx, pkg, wanted)
        return
    }
    if (Ui.useApps && openInApp(ctx, u)) return
    if (pkg.isNotBlank()) {
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(u)).setPackage(pkg)
            ctx.startActivity(i)
            return
        } catch (e: Exception) {
        }
    }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    } catch (e: Exception) {
    }
}

private val APP_HOSTS = mapOf(
    "youtube.com" to listOf("com.google.android.youtube"), "youtu.be" to listOf("com.google.android.youtube"),
    "vkvideo.ru" to listOf("com.vk.vkvideo", "com.vkontakte.android"), "vk.com" to listOf("com.vk.vkvideo", "com.vkontakte.android"),
    "rutube.ru" to listOf("ru.rutube.app"), "kinopoisk.ru" to listOf("ru.kinopoisk"), "ivi.ru" to listOf("ru.ivi.client"),
    "netflix.com" to listOf("com.netflix.mediaclient"), "crunchyroll.com" to listOf("com.crunchyroll.crunchyroid"),
    "primevideo.com" to listOf("com.amazon.avod.thirdpartyclient"), "okko.tv" to listOf("ru.more.play"), "litres.ru" to listOf("ru.litres.android")
)

// Сначала пробуем родное приложение сайта, браузер остаётся запасным
private fun openInApp(ctx: Context, url: String): Boolean {
    val uri = Uri.parse(url)
    val host = uri.host?.lowercase() ?: return false
    val apps = APP_HOSTS.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.value ?: return false
    for (app in apps) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(app))
            return true
        } catch (e: Exception) {
        }
    }
    if (android.os.Build.VERSION.SDK_INT >= 30) try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER))
        return true
    } catch (e: Exception) {
    }
    return false
}

fun shareList(ctx: Context, title: String, list: List<Item>) {
    val t = title + ":\n" + list.joinToString("\n") { "• " + it.title + (it.year?.let { y -> " ($y)" } ?: "") }
    try {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, t)
        }
        ctx.startActivity(Intent.createChooser(i, null))
    } catch (e: Exception) {
    }
}

// Параметры выбранного стиля оформления
data class Design(val id: String, val radius: Dp, val glass: Int, val big: Boolean, val damping: Float, val stiffness: Float)

val LocalDesign = compositionLocalOf { Design("material", 16.dp, 0, false, 0.7f, 450f) }

fun <T> Design.spec(): SpringSpec<T> = spring(dampingRatio = damping, stiffness = stiffness)

// Стеклянный стиль: 0 выключен, 1-3 сила эффекта
val LocalGlass = compositionLocalOf { 0 }

@Composable
fun Ic(res: Int, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Icon(painterResource(res), contentDescription = null, modifier = modifier, tint = tint)
}

// Лёгкий тактильный отклик (можно отключить в настройках)
@Composable
fun rememberTick(vm: Vm, strong: Boolean = false): () -> Unit {
    val h = androidx.compose.ui.platform.LocalContext.current
    return {
        if (vm.haptics) vibrate(h, if (strong) 35L else 14L)
    }
}

// Плавное появление с пружиной (с задержкой для «волны» в списках)
@Composable
fun Modifier.appear(delayMs: Int = 0): Modifier {
    if (!Ui.anim) return this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        shown = true
    }
    val d = LocalDesign.current
    val t by animateFloatAsState(if (shown) 1f else 0f, d.spec<Float>(), label = "appear")
    return this.graphicsLayer {
        alpha = t.coerceIn(0f, 1f)
        val k = 0.9f + 0.1f * t
        scaleX = k
        scaleY = k
        translationY = (1f - t.coerceIn(0f, 1f)) * 24f
    }
}

@Composable
fun panelColor(): Color {
    val g = LocalGlass.current
    val cs = MaterialTheme.colorScheme
    if (g == 0) return cs.surface
    val dark = cs.background.luminance() < 0.5f
    return if (dark) Color.White.copy(alpha = 0.04f + 0.035f * g) else Color.White.copy(alpha = 0.40f + 0.12f * g)
}

@Composable
fun glassBorder(): BorderStroke? {
    val g = LocalGlass.current
    if (g == 0) return null
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return BorderStroke(1.dp, Color.White.copy(alpha = if (dark) 0.14f else 0.75f))
}

@Composable
fun Modifier.panel(shape: Shape? = null): Modifier {
    val d = LocalDesign.current
    val sh = shape ?: RoundedCornerShape(d.radius)
    val g = LocalGlass.current
    val cs = MaterialTheme.colorScheme
    if (d.id == "material") return this.clip(sh).background(cs.surfaceVariant.copy(alpha = 0.75f))
    if (d.id == "oneui" || g == 0) return this.clip(sh).background(cs.surface)
    val dark = cs.background.luminance() < 0.5f
    val a = ((if (dark) 0.04f + 0.035f * g else 0.40f + 0.12f * g) * Ui.tint).coerceIn(0.02f, 0.9f)
    val top = Color.White.copy(alpha = (a + if (dark) 0.05f else 0.12f).coerceAtMost(0.95f))
    val bottom = Color.White.copy(alpha = a)
    val edge = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = ((if (dark) 0.32f else 0.95f) * Ui.shine).coerceIn(0f, 1f)),
            Color.White.copy(alpha = if (dark) 0.05f else 0.35f)
        )
    )
    return this.clip(sh).background(Brush.verticalGradient(listOf(top, bottom))).border(1.dp, edge, sh)
}

@Composable
fun AppBackground(level: Int) {
    if (Ui.wall.isNotBlank()) {
        Box(Modifier.fillMaxSize()) {
            Img("file://" + Ui.wall, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = Ui.dim)))
        }
        return
    }
    val cs = MaterialTheme.colorScheme
    if (Ui.amoled && cs.background.luminance() < 0.5f) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    if (level == 0) {
        Box(Modifier.fillMaxSize().background(cs.background))
        return
    }
    val dark = cs.background.luminance() < 0.5f
    val top = if (dark) Color(0xFF0B0A14) else Color(0xFFF3F0FB)
    val bottom = if (dark) Color(0xFF15122A) else Color(0xFFE6F0F7)
    val t = rememberInfiniteTransition(label = "aurora")
    val moving = t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "p"
    )
    val still = remember { mutableStateOf(0f) }
    val p by (if (level >= 2) moving else still)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom)))) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(cs.primary.copy(alpha = if (dark) 0.40f else 0.30f), Color.Transparent),
                    center = Offset(150f + 520f * p, 250f + 320f * p), radius = 1000f
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(Color(0xFF3FA7D6).copy(alpha = if (dark) 0.28f else 0.22f), Color.Transparent),
                    center = Offset(950f - 480f * p, 2100f - 380f * p), radius = 1100f
                )
            )
        )
        if (level >= 3) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(
                        listOf(Color(0xFFFF6FA8).copy(alpha = if (dark) 0.16f else 0.14f), Color.Transparent),
                        center = Offset(900f - 300f * p, 700f + 500f * p), radius = 800f
                    )
                )
            )
        }
    }
}

@Composable
fun AppBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    val d = LocalDesign.current
    if (d.big) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 44.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navigationIcon()
            Box(Modifier.weight(1f).padding(start = 8.dp)) {
                ProvideTextStyle(MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)) { title() }
            }
            actions()
        }
    } else {
        TopAppBar(
            title = title, navigationIcon = navigationIcon, actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent
            )
        )
    }
}

@Composable
fun Img(url: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, hi: Boolean = false, onError: () -> Unit = {}) {
    val ctx = LocalContext.current
    val u = remember(url, hi) { sharpUrl(url, hi) }
    val px = ((if (hi) 1400 else 640) * Ui.quality).toInt()
    val req = remember(u, px) { ImageRequest.Builder(ctx).data(u).size(px, px).memoryCacheKey("$u@$px").placeholderMemoryCacheKey("$u@$px").crossfade(150).build() }
    AsyncImage(
        model = req, contentDescription = null, contentScale = scale, modifier = modifier,
        filterQuality = FilterQuality.High, onError = { onError() }
    )
}

fun typeEmoji(t: String) = when (t) {
    "anime" -> "🍥"
    "tv" -> "📺"
    "manga" -> "📖"
    "book" -> "📚"
    "other" -> "✨"
    else -> "🎞️"
}

fun metaOf(i: Item): String =
    listOfNotNull(typeLabel(i.type), kindLabel(i.kind).takeIf { i.type == "anime" || i.type == "manga" }, i.year?.toString())
        .joinToString(" · ")

// Красивая заглушка вместо обложки: цвет зависит от названия
@Composable
fun Placeholder(item: Item, modifier: Modifier = Modifier) {
    val h = normTitle(item.title).hashCode() and 0x7fffffff
    val hue = (h % 360).toFloat()
    val c1 = Color.hsv(hue, 0.45f, 0.48f)
    val c2 = Color.hsv((hue + 40f) % 360f, 0.55f, 0.26f)
    Box(modifier.background(Brush.linearGradient(listOf(c1, c2))), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().padding(7.dp).border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(10.dp)))
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(typeEmoji(item.type), fontSize = 30.sp)
            if (!Ui.titles) {
            Spacer(Modifier.height(6.dp))
            Text(
                item.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis
            )
            }
        }
    }
}

@Composable
fun Badge2(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xB3000000))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Poster(item: Item, modifier: Modifier) {
    var failed by remember(item.poster) { mutableStateOf(false) }
    var fixed by remember(item.id) { mutableStateOf("") }
    val url = fixed.ifBlank { item.poster }
    if (url.isNotBlank() && !failed) Img(url, modifier, onError = { failed = true }) else Placeholder(item, modifier)
    if (failed || url.isBlank()) LaunchedEffect(item.id, item.poster) {
        val u = PosterFix.find(item)
        if (u.isNotBlank() && u != item.poster) { fixed = u; failed = false }
    }
}

@Composable
fun PosterCard(item: Item, small: Boolean = false, badges: Boolean = true) {
    Column(Modifier.fillMaxWidth()) {
        PosterArt(item, small, badges)
        if (Ui.below && Ui.titles) Text(
            item.title, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), minLines = 2, maxLines = 2,
            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PosterArt(item: Item, small: Boolean = false, badges: Boolean = true) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(2f / 3f)
            .shadow(5.dp, RoundedCornerShape(Ui.corner.dp))
            .clip(RoundedCornerShape(Ui.corner.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, Brush.verticalGradient(if (LocalDesign.current.id == "glass") listOf(Color(0x80FFFFFF), Color(0x14FFFFFF)) else listOf(Color.Transparent, Color.Transparent)), RoundedCornerShape(Ui.corner.dp))
    ) {
        Poster(item, Modifier.fillMaxSize())
        if (Ui.titles && !Ui.below) Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                .padding(8.dp, 28.dp, 8.dp, 8.dp)
        ) {
            Text(
                item.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
            )
            if (!small) Text(metaOf(item), color = Color(0xCCFFFFFF), style = MaterialTheme.typography.labelSmall)
            val total = item.episodes
            if (item.status == "watching" && total != null && total > 0) {
                LinearProgressIndicator(
                    progress = { (item.progress.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp)
                )
            }
        }
        val s = item.rating ?: item.score
        if (badges && Ui.badges && s != null) Badge2("★ %.1f".format(s), Modifier.align(Alignment.TopStart).padding(6.dp))
        val mark = (if (item.pinned) "📌 " else "") + (if (item.fav) "♥ " else "") + when (item.status) {
            "done" -> "✓"
            "watching" -> "▶"
            else -> ""
        }
        if (mark.isNotBlank()) Badge2(mark.trim(), Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

@Composable
fun progressText(item: Item): String {
    val t = item.episodes
    val u = unitLabel(item.type)
    return when {
        item.type == "other" -> statusName(item.status)
        t != null && item.progress > 0 -> "$u ${item.progress} из $t"
        t != null -> statusName(item.status) + " · $t"
        item.progress > 0 -> "$u ${item.progress}"
        else -> statusName(item.status)
    }
}

@Composable
fun ListRow(item: Item, onBump: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().panel().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(item, Modifier.size(64.dp, 96.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f)) {
            Text(
                (if (item.fav) "♥ " else "") + item.title, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge
            )
            Text(
                listOfNotNull(
                    typeLabel(item.type), item.year?.toString(), item.country.ifBlank { null },
                    (item.rating ?: item.score)?.let { "★ %.1f".format(it) }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
            )
            Text(
                progressText(item), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.genres.isNotBlank()) {
                Text(
                    item.genres, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (item.type != "other" && item.status != "done") {
            FilledTonalButton(onClick = onBump, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("+1") }
        }
    }
}

@Composable
fun CompactRow(item: Item) {
    Row(
        Modifier.fillMaxWidth().panel().padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(item, Modifier.size(34.dp, 50.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(
                (if (item.fav) "♥ " else "") + item.title, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium
            )
            Text(
                listOfNotNull(typeLabel(item.type), item.year?.toString()).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(progressText(item), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

// Нажатие открывает карточку (с пружинным откликом), долгое нажатие даёт быстрые действия
@Composable
fun Quick(vm: Vm, item: Item, onOpen: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val tick = rememberTick(vm)
    val strong = rememberTick(vm, true)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val d = LocalDesign.current
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, d.spec<Float>(), label = "press")
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.combinedClickable(
            interactionSource = src, indication = null,
            onClick = { tick(); onOpen() },
            onLongClick = { strong(); menu = true }
        )
    ) {
        content()
        if (menu) ModalBottomSheet(onDismissRequest = { menu = false }) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(item, Modifier.size(52.dp, 78.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(12.dp))
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            val site = primarySite(vm.sites, item.type)
            if (site != null) {
                DropdownMenuItem(
                    text = { Text("▶ " + site.name) },
                    onClick = { menu = false; vm.markOpened(item.id); openUrl(ctx, vm.browserPkg, vm.siteUrl(site, item)) }
                )
            }
            DropdownMenuItem(
                text = { Text(if (item.pinned) "Открепить" else "📌 Закрепить") },
                onClick = { menu = false; tick(); vm.togglePin(item.id) }
            )
            DropdownMenuItem(
                text = { Text(if (item.fav) "Убрать из избранного" else "♥ В избранное") },
                onClick = { menu = false; tick(); vm.toggleFav(item.id) }
            )
            STATUS_PICK.forEach { (k, l) ->
                DropdownMenuItem(text = { Text(l) }, onClick = { menu = false; tick(); vm.setStatus(item.id, k) })
            }
            if (item.type != "other") {
                DropdownMenuItem(
                    text = { Text("+1 " + unitLabel(item.type).lowercase()) },
                    onClick = { menu = false; tick(); vm.bump(item.id) }
                )
            }
            DropdownMenuItem(
                text = { Text("Скопировать название") },
                onClick = { menu = false; clip.setText(AnnotatedString(item.title)) }
            )
        }
    }
}

// Мягкая «таблетка» с пружинным нажатием и плавной сменой цвета
@Composable
fun SoftChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, d.spec<Float>(), label = "chip")
    val unsel = cs.onSurface.copy(alpha = if (d.id == "material") 0.08f else 0.05f)
    val on = when (d.id) { "oneui" -> cs.onSurface; "material" -> cs.secondaryContainer; else -> cs.primary }
    val ink = when (d.id) { "oneui" -> cs.surface; "material" -> cs.onSecondaryContainer; else -> cs.onPrimary }
    val bg by animateColorAsState(if (selected) on else unsel, label = "chipBg")
    val shape = if (d.id == "material" && !Ui.round) RoundedCornerShape(10.dp) else RoundedCornerShape(50)
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape).background(bg)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            style = MaterialTheme.typography.labelLarge.copy(
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.None
                )
            ),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) ink else cs.onSurface
        )
    }
}

// Мягкая кнопка: основная (цветная) или спокойная
@Composable
fun SoftButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, icon: Int? = null, enabled: Boolean = true
) {
    val d = LocalDesign.current
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.95f else 1f, d.spec<Float>(), label = "btn")
    val bg = if (primary) cs.primary else panelColor()
    val fg = if (primary) cs.onPrimary else cs.onSurface
    val shape = RoundedCornerShape((d.radius - 6.dp).coerceAtLeast(14.dp))
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(shape).background(bg)
            .then(if (primary) Modifier else Modifier.border(1.dp, cs.outline.copy(alpha = 0.28f), shape))
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Ic(icon, Modifier.size(18.dp), fg)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
    }
}

// Круглая кнопка (для «−» и «+»)
@Composable
fun RoundBtn(text: String, onClick: () -> Unit, enabled: Boolean = true, primary: Boolean = false) {
    val d = LocalDesign.current
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.86f else 1f, d.spec<Float>(), label = "rb")
    Box(
        Modifier.size(44.dp).graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .clip(RoundedCornerShape(50)).background(if (primary) cs.primary else cs.primaryContainer.copy(alpha = 0.6f))
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (primary) cs.onPrimary else cs.onSurface,
            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium
        )
    }
}

// Кружок оценки от 1 до 10
@Composable
fun RatingDot(n: Int, on: Boolean, onClick: () -> Unit) {
    val d = LocalDesign.current
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else if (on) 1.08f else 1f, d.spec<Float>(), label = "dot")
    val bg by animateColorAsState(if (on) cs.primary else panelColor(), label = "dotBg")
    Box(
        Modifier.size(36.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(50)).background(bg)
            .border(1.dp, cs.outline.copy(alpha = if (on) 0f else 0.28f), RoundedCornerShape(50))
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            n.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            color = if (on) cs.onPrimary else cs.onSurface
        )
    }
}

@Composable
fun Chips(
    options: List<Pair<String, String>>,
    selected: String,
    pad: Dp = 12.dp,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier.padding(horizontal = pad, vertical = 3.dp).panel(if (LocalDesign.current.id == "material" && !Ui.round) RoundedCornerShape(14.dp) else RoundedCornerShape(50))
            .horizontalScroll(rememberScrollState()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (k, label) -> SoftChip(label, selected == k, { onSelect(k) }) }
    }
}


@Composable
fun ItemRow(item: Item, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().panel()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(item, Modifier.size(64.dp, 96.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                listOfNotNull(typeLabel(item.type), item.year?.toString(), item.score?.let { "★ %.1f".format(it) })
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
            )
            if (item.genres.isNotBlank()) {
                Text(
                    item.genres, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.overview.isNotBlank()) {
                Text(
                    item.overview, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing()
    }
}

// Пружинное нажатие для любых элементов
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val d = LocalDesign.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, d.spec<Float>(), label = "pressable")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

// Тот же размер, что и у карточек, чтобы картинка взялась из памяти
fun prefetch(ctx: Context, urls: List<String>) {
    val px = (640 * Ui.quality).toInt()
    urls.filter { it.isNotBlank() }.forEach {
        val u = sharpUrl(it, false)
        ctx.imageLoader.enqueue(ImageRequest.Builder(ctx).data(u).size(px, px).memoryCacheKey("$u@$px").build())
    }
}
