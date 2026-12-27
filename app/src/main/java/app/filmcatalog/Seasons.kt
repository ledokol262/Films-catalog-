package app.filmcatalog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Открыть на YummyAnime сразу страницу тайтла, а не поиск в Google
fun openYummy(ctx: Context, pkg: String, title: String) {
    CoroutineScope(Dispatchers.Main).launch {
        val link = withContext(Dispatchers.IO) { YummySync.page(title) }
        openUrl(ctx, pkg, link)
    }
}

class Season(val label: String, val item: Item)

private val seasonCache = HashMap<String, List<Season>>()

// Продолжения получают номер сезона, всё связанное остаётся под своим названием
private suspend fun loadSeasons(src: String): List<Season> = withContext(Dispatchers.IO) {
    val p = src.split(":")
    if (p.size < 3 || p[0] != "shiki" || p[1] != "anime") return@withContext emptyList()
    try {
        val root = JSONObject(httpCall("https://shikimori.io/api/animes/${p[2]}/franchise"))
        val nodes = root.getJSONArray("nodes")
        val ids = (0 until nodes.length()).map { nodes.getJSONObject(it).getInt("id") }.take(50)
        if (ids.isEmpty()) return@withContext emptyList()
        val links = root.getJSONArray("links")
        val chain = hashSetOf(p[2].toInt())
        var grew = true
        while (grew) {
            grew = false
            for (i in 0 until links.length()) {
                val l = links.getJSONObject(i)
                if (l.optString("relation") !in listOf("sequel", "prequel")) continue
                val x = l.optInt("source_id")
                val y = l.optInt("target_id")
                if ((x in chain) != (y in chain)) { chain.add(x); chain.add(y); grew = true }
            }
        }
        val body = JSONObject().put("query", "{animes(ids:\"${ids.joinToString(",")}\",limit:50){id russian name kind episodes airedOn{year month day} poster{mainUrl}}}").toString()
        val a = JSONObject(httpCall("https://shikimori.io/api/graphql", body)).getJSONObject("data").getJSONArray("animes")
        fun date(o: JSONObject): Int {
            val d = o.optJSONObject("airedOn") ?: return 99999999
            return d.optInt("year", 9999) * 10000 + d.optInt("month") * 100 + d.optInt("day")
        }
        val sorted = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.jstr("kind") in listOf("tv", "movie", "ova", "ona") }
            .sortedBy { date(it) }
        val numbered = sorted.filter { it.jstr("kind") == "tv" && it.getString("id").toInt() in chain }.map { it.getString("id") }
        sorted.map { o ->
            val name = o.jstr(Lang.shiki).ifBlank { o.jstr("name") }
            val n = numbered.indexOf(o.getString("id"))
            Season(
                if (n >= 0 && numbered.size > 1) "${n + 1} сезон" else name,
                Item(
                    id = java.util.UUID.randomUUID().toString(), title = name, type = "anime",
                    year = o.optJSONObject("airedOn")?.optInt("year")?.takeIf { it > 0 },
                    poster = o.optJSONObject("poster")?.jstr("mainUrl") ?: "",
                    src = "shiki:anime:" + o.getString("id"),
                    episodes = o.optInt("episodes").takeIf { it > 0 }, alt = o.jstr("name")
                )
            )
        }
    } catch (e: Exception) { emptyList() }
}

// Сезоны стопкой: нажатие раскрывает действия, добавлять в каталог не обязательно
@Composable
fun SeasonSwitcher(vm: Vm, current: Item, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var list by remember(current.src) { mutableStateOf(seasonCache[current.src] ?: emptyList()) }
    var open by remember(current.src) { mutableStateOf("") }
    var all by remember(current.src) { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Item?>(null) }
    LaunchedEffect(current.src) {
        if (list.isEmpty()) {
            list = loadSeasons(current.src)
            if (list.isNotEmpty()) seasonCache[current.src] = list
        }
    }
    preview?.let { PreviewDialog(vm, it) { preview = null } }
    if (list.size < 2) return
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().panel().animateContentSize().padding(8.dp)) {
        Text("Сезоны и истории", Modifier.padding(6.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val shown = if (all) list else list.take(5)
        shown.forEach { s ->
            val season = s.item
            val here = season.src == current.src
            val known = vm.items.firstOrNull { it.src == season.src }
            Column(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(16.dp))
                    .background(cs.primary.copy(alpha = if (here) 0.16f else 0.05f))
                    .clickable { open = if (open == season.src) "" else season.src }.padding(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Poster(season, Modifier.size(42.dp, 60.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.label, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(season.title.takeIf { it != s.label }, season.year?.toString(), season.episodes?.let { "$it эп." }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                        )
                    }
                    if (known?.status == "done") Text("✓", color = cs.primary)
                }
                if (open == season.src && !here) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        vm.sites.filter { siteMatches(it, "anime") }.sortedByDescending { it.name == Ui.defaults["anime"] }.forEach { site ->
                            SoftChip("▶ " + site.name, false, { openUrl(ctx, vm.browserPkg, vm.siteUrl(site, season)) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (known != null) Button(onClick = { onOpen(known.id) }) { Text("Открыть карточку") }
                        else {
                            Button(onClick = { preview = season }) { Text("Подробнее") }
                            OutlinedButton(onClick = { vm.add(season); vm.enrichMissing() }) { Text("В каталог") }
                        }
                    }
                }
            }
        }
        if (list.size > 5) TextButton(onClick = { all = !all }) { Text(if (all) "Свернуть" else "Показать все (${list.size})") }
    }
}
