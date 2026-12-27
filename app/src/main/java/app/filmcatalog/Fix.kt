@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.filmcatalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Народные названия: запрос -> (название для поиска, примета правильной карточки)
private val ALIASES = mapOf(
    "ре зеро" to ("Re:Zero kara Hajimeru Isekai Seikatsu" to "re zero"),
    "ре:зеро" to ("Re:Zero kara Hajimeru Isekai Seikatsu" to "re zero"),
    "re zero" to ("Re:Zero kara Hajimeru Isekai Seikatsu" to "re zero"),
    "коносуба" to ("Kono Subarashii Sekai ni Shukufuku wo!" to "subarashii"),
    "сао" to ("Sword Art Online" to "sword art"),
    "ванпанчмен" to ("One Punch Man" to "one punch")
)

fun aliasOf(q: String): String = ALIASES[q.trim().lowercase()]?.first ?: q

fun wrongAlias(i: Item): Boolean {
    val a = ALIASES[i.title.trim().lowercase()] ?: return false
    return i.src.isNotBlank() && !(i.alt + " " + i.title).lowercase().replace(":", " ").contains(a.second)
}

// Если обложка не открывается, берём её по номеру того же самого тайтла
object PosterFix {
    var save: ((String, String) -> Unit)? = null
    private val lock = Mutex()
    private val cache = HashMap<String, String>()
    private val miss = HashSet<String>()

    fun retry() = miss.clear()

    suspend fun find(i: Item): String {
        cache[i.id]?.let { return it }
        if (i.id in miss) return ""
        val url = lock.withLock {
            withContext(Dispatchers.IO) {
                delay(if (i.type == "book") 300 else 1500) // AniList пускает около 30 запросов в минуту
                (if (i.type == "book") wiki(i) else shikiPoster(i).ifBlank { byId(i) }).takeIf { it != i.poster }.orEmpty()
                    .ifBlank { if (i.type == "anime" || i.type == "manga") Api.altPoster(i) else "" }
                    .ifBlank { if (i.type == "book") openLibrary(i.title).ifBlank { googleBook(i.title) } else "" }
                    .ifBlank { wiki(i) }
                    .ifBlank { wikiEn(i) }
            }
        }
        if (url.isBlank()) miss.add(i.id)
        if (url.isNotBlank() && url != i.poster) {
            cache[i.id] = url
            save?.invoke(i.id, url)
        }
        return url
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private fun openLibrary(title: String): String = try {
        val docs = JSONObject(httpCall("https://openlibrary.org/search.json?limit=15&fields=cover_i,title&q=" + enc(title), attempts = 1))
            .getJSONArray("docs")
        (0 until docs.length()).map { docs.getJSONObject(it) }.filter { normTitle(it.optString("title")) == normTitle(title) }
            .map { it.optInt("cover_i") }.firstOrNull { it > 0 }
            ?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" } ?: ""
    } catch (e: Exception) { "" }

    private fun googleBook(title: String): String = try {
        val a = JSONObject(httpCall("https://www.googleapis.com/books/v1/volumes?maxResults=8&q=intitle:" + enc(title), attempts = 1))
            .getJSONArray("items")
        (0 until a.length()).map { a.getJSONObject(it).getJSONObject("volumeInfo") }
            .filter { normTitle(it.optString("title")) == normTitle(title) }.map {
            it.optJSONObject("imageLinks")?.optString("thumbnail").orEmpty()
        }.firstOrNull { it.isNotBlank() }?.replace("http://", "https://") ?: ""
    } catch (e: Exception) { "" }

    private fun wikiEn(i: Item): String = if (i.alt.isBlank()) "" else try {
        val pages = JSONObject(httpCall("https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=5" +
            "&prop=pageimages&piprop=thumbnail&pithumbsize=600&pilicense=any&gsrsearch=" + enc(i.alt), attempts = 1))
            .getJSONObject("query").getJSONObject("pages")
        val want = normTitle(i.alt)
        pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
            .filter { dice(normTitle(it.optString("title")), want) >= 0.6 }
            .mapNotNull { it.optJSONObject("thumbnail")?.optString("source") }.firstOrNull() ?: ""
    } catch (e: Exception) { "" }

    // Картинка из статьи русской Википедии; название статьи должно совпадать с тайтлом
    private fun wiki(i: Item): String = try {
        val hint = when (i.type) { "book" -> "книга"; "movie" -> "фильм"; "tv" -> "сериал"; "anime" -> "аниме"; "manga" -> "манга"; else -> "" }
        val pages = JSONObject(httpCall("https://${Lang.wiki}.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=5" +
            "&prop=pageimages&piprop=thumbnail&pithumbsize=600&pilicense=any&gsrsearch=" + enc(i.title + " " + hint), attempts = 1))
            .getJSONObject("query").getJSONObject("pages")
        val want = normTitle(i.title)
        pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
            .filter { normTitle(it.optString("title").substringBefore(" (")) == want }
            .mapNotNull { it.optJSONObject("thumbnail")?.optString("source") }.firstOrNull() ?: ""
    } catch (e: Exception) { "" }

    private fun shikiPoster(i: Item): String {
        val p = i.src.split(":")
        if (p.size < 3 || p[0] != "shiki") return ""
        val id = p[2].toIntOrNull() ?: return ""
        val root = if (p[1] == "manga") "mangas" else "animes"
        return try {
            val body = JSONObject().put("query", "{$root(ids:\"$id\"){poster{originalUrl mainUrl}}}").toString()
            val poster = JSONObject(httpCall("https://shikimori.io/api/graphql", body, attempts = 1))
                .getJSONObject("data").getJSONArray(root).getJSONObject(0).getJSONObject("poster")
            poster.optString("originalUrl").ifBlank { poster.optString("mainUrl") }
        } catch (e: Exception) { "" }
    }

    private fun byId(i: Item): String {
        val p = i.src.split(":")
        if (p.size < 3 || p[0] !in listOf("shiki", "anilist")) return ""
        val id = p[2].toIntOrNull() ?: return ""
        val type = if (p[1] == "manga") "MANGA" else "ANIME"
        val key = if (p[0] == "shiki") "idMal" else "id"
        try {
            val body = JSONObject().put("query", "query{Media($key:$id,type:$type){coverImage{extraLarge large}}}").toString()
            val c = JSONObject(httpCall("https://graphql.anilist.co", body, attempts = 1))
                .getJSONObject("data").getJSONObject("Media").getJSONObject("coverImage")
            return c.optString("extraLarge").ifBlank { c.optString("large") }
        } catch (e: Exception) {
        }
        if (p[0] != "shiki") return ""
        return try {
            JSONObject(httpCall("https://api.jikan.moe/v4/${p[1]}/$id", attempts = 1))
                .getJSONObject("data").getJSONObject("images").getJSONObject("jpg").optString("large_image_url")
        } catch (e: Exception) { "" }
    }
}

// Выбор в нижней шторке вместо длинного меню
@Composable
fun DropChip(label: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SoftChip("$label ▾", false, { open = true })
    if (open) ModalBottomSheet(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f), onDismissRequest = { open = false }) {
        FlowRow(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (k, l) ->
                SoftChip(if (l == "Ecchi") "Этти" else l, label == l || label.endsWith(": $l"), { open = false; onSelect(k) })
            }
        }
    }
}

// Список аниме из открытого профиля Shikimori: точные номера, статусы и оценки
suspend fun shikiList(nick: String): List<Item> = withContext(Dispatchers.IO) {
    try {
        val name = java.net.URLEncoder.encode(nick.trim(), "UTF-8").replace("+", "%20")
        val a = JSONArray(httpCall("https://shikimori.io/api/users/$name/anime_rates?is_nickname=1&limit=5000"))
        (0 until a.length()).mapNotNull {
            val r = a.getJSONObject(it)
            val m = r.getJSONObject("anime")
            val state = r.optString("status")
            if (state == "dropped") null else Item(
                id = java.util.UUID.randomUUID().toString(),
                title = m.jstr(Lang.shiki).ifBlank { m.jstr("name") },
                type = "anime",
                year = m.jstr("aired_on").take(4).toIntOrNull(),
                rating = r.optInt("score").takeIf { s -> s > 0 }?.toDouble(),
                status = when (state) { "completed" -> "done"; "watching", "rewatching" -> "watching"; else -> "plan" },
                src = "shiki:anime:" + m.getInt("id"),
                progress = r.optInt("episodes"),
                alt = m.jstr("name")
            )
        }
    } catch (e: Exception) { emptyList() }
}
