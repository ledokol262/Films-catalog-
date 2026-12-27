package app.filmcatalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlinx.coroutines.awaitAll
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class HttpEx(val code: Int, msg: String) : Exception(msg)

internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

// Запрос с повторами: при сбоях сети, 429 и 5xx пробуем ещё раз
internal fun httpCall(url: String, body: String? = null, readMs: Int = 15000, attempts: Int = 3): String {
    var last: Exception = Exception("Нет соединения")
    for (n in 1..attempts) {
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = readMs
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "FilmCatalog/4.0 (Android)")
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code in 200..299) return text
            last = HttpEx(code, "Ошибка сервера: $code")
            if (code != 429 && code < 500) throw last
        } catch (e: HttpEx) {
            if (e.code != 429 && e.code < 500) throw e
            last = e
        } catch (e: Exception) {
            last = e
        }
        if (n < attempts) Thread.sleep(700L * n)
    }
    throw last
}

private fun clean(s: String): String = s
    .replace(Regex("\\[\\[([^\\]|]*)(\\|[^\\]]*)?\\]\\]"), "$1")
    .replace(Regex("\\[/?[a-zA-Z_]+(=[^\\]]*)?\\]"), "")
    .replace(Regex("<[^>]*>"), "")
    .replace("\r", "")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()

// ---------- Shikimori: аниме и манга на русском ----------
object Shiki {
    private val bases = listOf("https://shikimori.io", "https://shikimori.one", "https://shikimori.me")

    @Volatile
    private var base: String? = null

    private fun <T> withBase(f: (String) -> T): T {
        var last: Exception = Exception("Shikimori недоступен")
        for (b in (listOfNotNull(base) + bases).distinct()) {
            try {
                val r = f(b)
                base = b
                return r
            } catch (e: Exception) {
                last = e
            }
        }
        throw last
    }

    private fun country(kind: String, manga: Boolean): String = when {
        manga && kind == "manhwa" -> "Южная Корея"
        manga && kind == "manhua" -> "Китай"
        else -> "Япония"
    }

    private fun parse(arr: JSONArray, b: String, manga: Boolean): List<Item> =
        (0 until arr.length()).mapNotNull { i ->
            val m = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = m.jstr("name")
            val ru = m.jstr(Lang.shiki)
            if (name.isBlank() && ru.isBlank()) return@mapNotNull null
            val img = m.optJSONObject("image")?.jstr("original") ?: ""
            val score = m.jstr("score").toDoubleOrNull()
            val date = m.jstr("aired_on").ifBlank { m.jstr("released_on") }
            val eps = if (manga) m.jint("chapters") else m.jint("episodes")
            Item(
                id = UUID.randomUUID().toString(),
                title = ru.ifBlank { name },
                alt = if (ru.isBlank()) "" else name,
                type = if (manga) "manga" else "anime",
                year = date.take(4).toIntOrNull(),
                score = if (score == null || score == 0.0) null else score,
                poster = if (img.isBlank() || img.contains("/missing_")) "" else b + img.substringBefore("?"),
                src = "shiki:" + (if (manga) "manga" else "anime") + ":" + m.optInt("id"),
                episodes = eps?.takeIf { it > 0 },
                country = country(m.jstr("kind"), manga),
                kind = m.jstr("kind"),
                date = date,
                detailed = false,
                added = System.currentTimeMillis()
            )
        }

    fun query(manga: Boolean, params: String, limit: Int): List<Item> = withBase { b ->
        val kind = if (manga) "mangas" else "animes"
        parse(JSONArray(httpCall("$b/api/$kind?limit=$limit&$params")), b, manga)
    }

    fun search(q: String, manga: Boolean): List<Item> = withBase { b ->
        val kind = if (manga) "mangas" else "animes"
        val order = if (q.isBlank()) "&order=popularity&status=ongoing" else "&order=popularity"
        val find = if (q.isBlank()) "" else "&search=${enc(aliasOf(q))}"
        val arr = JSONArray(httpCall("$b/api/$kind?limit=20$order$find"))
        val list = parse(arr, b, manga)
        val n = normTitle(aliasOf(q))
        // сначала точное совпадение и сериал, потом всё остальное
        if (n.isEmpty()) list else list.sortedBy { h ->
            val names = listOf(h.title, h.alt).map { normTitle(it) }
            var r = if (names.any { it == n }) 0 else if (names.any { it.startsWith(n) }) 1 else 2
            if (h.kind == "music" || h.kind == "pv" || h.kind == "cm") r += 3
            r * 10 + (if (h.kind == "tv" || manga) 0 else 1)
        }
    }

    private fun relatedOf(b: String, manga: Boolean, id: String): String {
        val arr = JSONArray(httpCall("$b/api/${if (manga) "mangas" else "animes"}/$id/related"))
        val skip = setOf("Other", "Character")
        val out = ArrayList<Pair<Int, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rel = o.jstr("relation")
            if (rel in skip) continue
            val isManga = o.optJSONObject("manga") != null
            val m = o.optJSONObject("anime") ?: o.optJSONObject("manga") ?: continue
            val sid = m.optInt("id")
            val name = m.jstr(Lang.shiki).ifBlank { m.jstr("name") }.replace("\t", " ").replace("\n", " ")
            if (sid == 0 || name.isBlank()) continue
            val img = m.optJSONObject("image")?.jstr("original") ?: ""
            val year = (m.jstr("aired_on").ifBlank { m.jstr("released_on") }).take(4).toIntOrNull()
            val eps = if (isManga) m.jint("chapters") else m.jint("episodes")
            val rank = when (rel) { "Prequel" -> 0; "Sequel" -> 1; "Parent story" -> 2; else -> 3 }
            out.add(
                rank to listOf(
                    o.jstr("relation_russian").ifBlank { rel }, "shiki:" + (if (isManga) "manga" else "anime") + ":" + sid,
                    if (isManga) "manga" else "anime", name, if (img.isBlank() || img.contains("/missing_")) "" else b + img.substringBefore("?"),
                    year?.toString() ?: "", eps?.takeIf { it > 0 }?.toString() ?: ""
                ).joinToString("\t")
            )
        }
        return out.sortedBy { it.first }.take(14).joinToString("\n") { it.second }
    }

    fun relatedFor(item: Item): String {
        val parts = item.src.split(":")
        if (parts.size < 3) return ""
        return try { withBase { b -> relatedOf(b, parts[1] == "manga", parts[2]) } } catch (e: Exception) { "" }
    }

    fun details(item: Item): Item {
        val parts = item.src.split(":")
        if (parts.size < 3) return item.copy(detailed = true)
        val manga = parts[1] == "manga"
        return withBase { b ->
            val o = JSONObject(httpCall("$b/api/${if (manga) "mangas" else "animes"}/${parts[2]}"))
            val ga = o.optJSONArray("genres")
            val genres = if (ga == null) item.genres else
                (0 until ga.length()).map { ga.getJSONObject(it).jstr(Lang.shiki).ifBlank { ga.getJSONObject(it).jstr("name") } }
                    .filter { it.isNotBlank() }.joinToString(", ")
            val eps = if (manga) o.jint("chapters") else o.jint("episodes")
            item.copy(
                genres = genres,
                overview = clean(o.jstr("description")).ifBlank { item.overview },
                episodes = eps?.takeIf { it > 0 } ?: item.episodes,
                runtime = o.jint("duration")?.takeIf { it > 0 } ?: item.runtime,
                related = (try { relatedOf(b, manga, parts[2]) } catch (e: Exception) { "" }).ifBlank { "none" },
                detailed = true
            )
        }
    }
}

object Api {
    private const val TMDB = "https://api.themoviedb.org/3"
    private const val IMG = "https://image.tmdb.org/t/p/"

    private val tmdbGenres = mapOf(
        28 to "Боевик", 12 to "Приключения", 16 to "Мультфильм", 35 to "Комедия", 80 to "Криминал",
        99 to "Документальный", 18 to "Драма", 10751 to "Семейный", 14 to "Фэнтези", 36 to "История",
        27 to "Ужасы", 10402 to "Музыка", 9648 to "Детектив", 10749 to "Мелодрама", 878 to "Фантастика",
        10770 to "ТВ-фильм", 53 to "Триллер", 10752 to "Военный", 37 to "Вестерн",
        10759 to "Боевик и приключения", 10762 to "Детский", 10763 to "Новости", 10764 to "Реалити-шоу",
        10765 to "Фантастика и фэнтези", 10766 to "Мыльная опера", 10767 to "Ток-шоу", 10768 to "Война и политика"
    )

    private val aniGenres = mapOf(
        "Action" to "Боевик", "Adventure" to "Приключения", "Comedy" to "Комедия", "Drama" to "Драма",
        "Fantasy" to "Фэнтези", "Horror" to "Ужасы", "Mahou Shoujo" to "Махо-сёдзё", "Mecha" to "Меха",
        "Music" to "Музыка", "Mystery" to "Детектив", "Psychological" to "Психологическое",
        "Romance" to "Романтика", "Sci-Fi" to "Фантастика", "Slice of Life" to "Повседневность",
        "Sports" to "Спорт", "Supernatural" to "Сверхъестественное", "Thriller" to "Триллер"
    )

    // небольшой кэш на 5 минут: повторные запросы не нагружают сервисы
    private val cache = HashMap<String, Pair<Long, List<Item>>>()

    private fun cached(key: String, load: () -> List<Item>): List<Item> {
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val c = cache[key]
            if (c != null && now - c.first < 300000 && c.second.isNotEmpty()) return c.second
        }
        val r = load()
        if (r.isNotEmpty()) synchronized(cache) {
            if (cache.size > 60) cache.clear()
            cache[key] = now to r
        }
        return r
    }

    private fun need(key: String) {
        if (key.isBlank()) throw Exception("Для фильмов и сериалов нужен ключ TMDB: добавьте его в настройках (⚙)")
    }

    private fun tmdbItem(m: JSONObject, mt: String): Item {
        val date = m.jstr("release_date").ifBlank { m.jstr("first_air_date") }
        val p = m.jstr("poster_path")
        val b = m.jstr("backdrop_path")
        val gids = m.optJSONArray("genre_ids")
        val genres = if (gids == null) "" else
            (0 until gids.length()).mapNotNull { tmdbGenres[gids.optInt(it)] }.joinToString(", ")
        val vote = m.jdbl("vote_average")
        val oc = m.optJSONArray("origin_country")?.optString(0) ?: ""
        val title = m.jstr("title").ifBlank { m.jstr("name") }
        val orig = m.jstr("original_title").ifBlank { m.jstr("original_name") }
        return Item(
            id = UUID.randomUUID().toString(),
            title = title,
            alt = if (orig == title) "" else orig,
            type = if (mt == "tv") "tv" else "movie",
            year = date.take(4).toIntOrNull(),
            score = if (vote == null || vote == 0.0) null else vote,
            poster = if (p.isBlank()) "" else IMG + "w500" + p,
            backdrop = if (b.isBlank()) "" else IMG + "w1280" + b,
            overview = m.jstr("overview"),
            genres = genres,
            src = "tmdb:" + mt + ":" + m.optInt("id"),
            country = countryName(oc),
            date = date,
            added = System.currentTimeMillis()
        )
    }

    private fun tmdbList(url: String, forced: String?): List<Item> {
        val arr = JSONObject(httpCall(url)).getJSONArray("results")
        val out = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val mt = forced ?: m.jstr("media_type")
            if (mt != "movie" && mt != "tv") continue
            val x = tmdbItem(m, mt)
            if (x.title.isNotBlank()) out.add(x)
        }
        return out
    }

    private fun tmdbSearch(q: String, key: String): List<Item> {
        need(key)
        return tmdbList("$TMDB/search/multi?api_key=${enc(key)}&language=${Lang.tmdb}&query=${enc(q)}", null)
    }

    private fun animeSearch(q: String): List<Item> {
        val r = try { Shiki.search(q, false) } catch (e: Exception) { emptyList() }
        return if (r.isNotEmpty()) r else anilist(q, "ANIME")
    }

    private fun mangaSearch(q: String): List<Item> {
        val r = try { Shiki.search(q, true) } catch (e: Exception) { emptyList() }
        return if (r.isNotEmpty()) r else anilist(q, "MANGA")
    }

    suspend fun altPoster(i: Item): String = withContext(Dispatchers.IO) {
        val q = i.alt.ifBlank { i.title }
        val n = normTitle(q)
        try {
            anilist(q, if (i.type == "manga") "MANGA" else "ANIME")
                .firstOrNull { h -> listOf(h.title, h.alt).any { normTitle(it) == n } }?.poster ?: ""
        } catch (e: Exception) { "" }
    }

    suspend fun searchTmdb(q: String, key: String): List<Item> = withContext(Dispatchers.IO) { tmdbSearch(q, key) }

    suspend fun wiki(q: String): List<Item> = withContext(Dispatchers.IO) { wikiBlocking(q) }

    // Русская версия названия для аниме и манги (для старых карточек)
    suspend fun shikiBest(q: String, manga: Boolean): Item? = withContext(Dispatchers.IO) {
        try { Shiki.search(q, manga).firstOrNull() } catch (e: Exception) { null }
    }

    suspend fun search(q0: String, type: String, key: String): List<Item> = withContext(Dispatchers.IO) {
        val q = q0.trim().replace(Regex("\\s+"), " ")
        cached("s|$type|${q.lowercase()}|${key.isNotBlank()}") {
            when (type) {
                "anime" -> animeSearch(q)
                "manga" -> mangaSearch(q)
                "book" -> books(q)
                "other" -> wikiBlocking(q)
                "movie", "tv" -> tmdbSearch(q, key).filter { it.type == type }
                else -> emptyList()
            }
        }.let { r ->
            if (type != "all" && type != "") r else allSearch(q, key)
        }
    }

    private suspend fun allSearch(q: String, key: String): List<Item> = coroutineScope {
        var err: String? = null
        val t = async {
            if (key.isBlank()) emptyList<Item>() else try { tmdbSearch(q, key) } catch (e: Exception) { err = e.message; emptyList<Item>() }
        }
        val a = async { try { animeSearch(q) } catch (e: Exception) { err = e.message; emptyList<Item>() } }
        val m = async { try { mangaSearch(q) } catch (e: Exception) { err = e.message; emptyList<Item>() } }
        val all = t.await() + a.await().take(6) + m.await().take(4)
        if (all.isEmpty()) {
            if (key.isBlank()) need(key)
            val e = err
            if (e != null) throw Exception(e)
        }
        all
    }

    suspend fun trending(type: String, key: String): List<Item> = withContext(Dispatchers.IO) {
        cached("t|$type|${key.isNotBlank()}") {
            when (type) {
                "anime" -> animeSearch("")
                "manga" -> mangaSearch("")
                "book", "other" -> emptyList()
                "movie" -> {
                    need(key)
                    tmdbList("$TMDB/trending/movie/week?api_key=${enc(key)}&language=${Lang.tmdb}", "movie")
                }
                "tv" -> {
                    need(key)
                    tmdbList("$TMDB/trending/tv/week?api_key=${enc(key)}&language=${Lang.tmdb}", "tv")
                }
                else -> {
                    val a = try { animeSearch("").take(6) } catch (e: Exception) { emptyList() }
                    if (key.isBlank()) {
                        if (a.isEmpty()) need(key)
                        a
                    } else tmdbList("$TMDB/trending/all/week?api_key=${enc(key)}&language=${Lang.tmdb}", null) + a
                }
            }
        }
    }

    private fun safeList(f: () -> List<Item>): List<Item> = try { f() } catch (e: Exception) { emptyList() }

    // Новинки: подборки из нескольких источников
    suspend fun discover(cat: String, key: String): List<Pair<String, List<Item>>> = withContext(Dispatchers.IO) {
        if ((cat == "movie" || cat == "tv") && key.isBlank()) need(key)
        val k = enc(key)
        val defs: List<Pair<String, () -> List<Item>>> = when (cat) {
            "movie" -> listOf(
                "Сейчас в кино" to { tmdbList("$TMDB/movie/now_playing?api_key=$k&language=${Lang.tmdb}&region=RU", "movie") },
                "Скоро в кино" to { tmdbList("$TMDB/movie/upcoming?api_key=$k&language=${Lang.tmdb}&region=RU", "movie") },
                "Популярное сегодня" to { tmdbList("$TMDB/trending/movie/day?api_key=$k&language=${Lang.tmdb}", "movie") },
                "В тренде недели" to { tmdbList("$TMDB/trending/movie/week?api_key=$k&language=${Lang.tmdb}", "movie") }
            )
            "tv" -> listOf(
                "Выходят сейчас" to { tmdbList("$TMDB/tv/on_the_air?api_key=$k&language=${Lang.tmdb}", "tv") },
                "Популярное сегодня" to { tmdbList("$TMDB/trending/tv/day?api_key=$k&language=${Lang.tmdb}", "tv") },
                "Любимое зрителями" to { tmdbList("$TMDB/tv/popular?api_key=$k&language=${Lang.tmdb}", "tv") }
            )
            "manga" -> listOf(
                "Выходит сейчас" to { Shiki.query(true, "status=ongoing&order=popularity", 24) },
                "Анонсы" to { Shiki.query(true, "status=anons&order=popularity", 24) },
                "В тренде (AniList)" to { anilist(null, "MANGA") }
            )
            else -> listOf(
                "Выходит сейчас" to { Shiki.query(false, "status=ongoing&order=popularity", 24) },
                "Анонсы" to { Shiki.query(false, "status=anons&order=popularity", 24) },
                "Лучшее из выходящего" to { Shiki.query(false, "status=ongoing&order=ranked", 24) },
                "Новые релизы" to { Shiki.query(false, "status=released&order=aired_on", 24) },
                "В тренде (AniList)" to { anilist(null, "ANIME") }
            )
        }
        coroutineScope {
            defs.map { (title, f) -> async { title to safeList(f) } }.awaitAll().filter { it.second.isNotEmpty() }
        }
    }

    // Пытается сама найти адрес поиска сайта: форму поиска на главной или движок DLE
    suspend fun detectSearch(input: String): String? = withContext(Dispatchers.IO) { detectBlocking(input) }

    private fun detectBlocking(input: String): String? {
        return try {
            val base = if (input.startsWith("http")) input else "https://$input"
            val c = URL(base).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = true
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
            )
            if (c.responseCode !in 200..299) return null
            val finalUrl = c.url
            val html = c.inputStream.bufferedReader().use { it.readText() }.take(400000)
            val names = setOf("q", "query", "search", "story", "s", "keyword", "text", "searchword", "find", "term")
            fun attr(tag: String, a: String): String? =
                Regex("(?i)\\b" + a + "\\s*=\\s*[\"']([^\"']*)[\"']").find(tag)?.groupValues?.get(1)
            for (m in Regex("(?is)<form\\b([^>]*)>(.*?)</form>").findAll(html)) {
                val attrs = m.groupValues[1]
                val body = m.groupValues[2]
                val method = (attr(attrs, "method") ?: "get").lowercase()
                if (method != "get") continue
                val inputs = Regex("(?is)<input\\b[^>]*>").findAll(body).map { it.value }.toList()
                val si = inputs.firstOrNull { t ->
                    val n = attr(t, "name")?.lowercase()
                    val ty = attr(t, "type")?.lowercase()
                    n != null && (n in names || ty == "search")
                } ?: continue
                val sName = attr(si, "name") ?: continue
                val action = URL(finalUrl, attr(attrs, "action") ?: "").toString()
                val params = ArrayList<String>()
                for (t in inputs) {
                    val n = attr(t, "name") ?: continue
                    if (t === si || n == sName) continue
                    if ((attr(t, "type") ?: "").lowercase() == "hidden") params.add(enc(n) + "=" + enc(attr(t, "value") ?: ""))
                }
                params.add(enc(sName) + "={q}")
                val sep = if (action.contains("?")) "&" else "?"
                return action.substringBefore("#") + sep + params.joinToString("&").replace("%7Bq%7D", "{q}")
            }
            if (html.contains("DataLife Engine", true) || html.contains("subaction=search") || html.contains("do=search")) {
                return finalUrl.protocol + "://" + finalUrl.host + "/index.php?do=search&subaction=search&story={q}"
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private const val ANI_COMMON =
        "id title{romaji english} seasonYear startDate{year} coverImage{extraLarge large} bannerImage " +
            "description(asHtml:false) averageScore genres countryOfOrigin"

    private fun anilist(q: String?, kind: String): List<Item> {
        val extra = if (kind == "ANIME") " episodes trailer{id site}" else " chapters volumes"
        val fields = ANI_COMMON + extra
        val query = if (q.isNullOrBlank())
            "query{Page(perPage:20){media(type:$kind,sort:TRENDING_DESC,isAdult:false){$fields}}}"
        else
            "query(\$s:String){Page(perPage:12){media(search:\$s,type:$kind,isAdult:false){$fields}}}"
        val body = JSONObject().put("query", query)
        if (!q.isNullOrBlank()) body.put("variables", JSONObject().put("s", q))
        val arr = JSONObject(httpCall("https://graphql.anilist.co", body.toString()))
            .getJSONObject("data").getJSONObject("Page").getJSONArray("media")
        val isAnime = kind == "ANIME"
        return (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            val t = m.getJSONObject("title")
            val year = m.jint("seasonYear") ?: m.optJSONObject("startDate")?.jint("year")
            val ci = m.optJSONObject("coverImage")
            val cover = (ci?.jstr("extraLarge") ?: "").ifBlank { ci?.jstr("large") ?: "" }
            val tr = m.optJSONObject("trailer")
            val trailer = if (tr != null && tr.jstr("site").equals("youtube", true) && tr.jstr("id").isNotBlank())
                "https://www.youtube.com/watch?v=" + tr.jstr("id") else ""
            val ga = m.optJSONArray("genres")
            val genres = if (ga == null) "" else
                (0 until ga.length()).map { aniGenres[ga.optString(it)] ?: ga.optString(it) }.joinToString(", ")
            val en = t.jstr("english")
            val ro = t.jstr("romaji")
            Item(
                id = UUID.randomUUID().toString(),
                title = en.ifBlank { ro },
                alt = if (en.isNotBlank() && ro != en) ro else "",
                type = if (isAnime) "anime" else "manga",
                year = year,
                score = m.jdbl("averageScore")?.let { it / 10.0 },
                poster = cover,
                backdrop = m.jstr("bannerImage"),
                overview = m.jstr("description").replace(Regex("<[^>]*>"), "").trim(),
                genres = genres,
                src = "anilist:" + (if (isAnime) "anime" else "manga") + ":" + m.optInt("id"),
                episodes = if (isAnime) m.jint("episodes") else m.jint("chapters"),
                trailer = trailer,
                country = countryName(m.jstr("countryOfOrigin")),
                detailed = true,
                added = System.currentTimeMillis()
            )
        }
    }

    private fun books(q: String): List<Item> {
        fun load(extra: String): List<Item> {
            val arr = JSONObject(
                httpCall("https://www.googleapis.com/books/v1/volumes?q=${enc(q)}&maxResults=12&printType=books$extra")
            ).optJSONArray("items") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val v = o.optJSONObject("volumeInfo") ?: return@mapNotNull null
                val title = v.jstr("title")
                if (title.isBlank()) return@mapNotNull null
                val au = v.optJSONArray("authors")
                val authors = if (au == null) "" else (0 until au.length()).joinToString(", ") { au.optString(it) }
                val ca = v.optJSONArray("categories")
                val cats = if (ca == null) "" else (0 until ca.length()).joinToString(", ") { ca.optString(it) }
                val img = (v.optJSONObject("imageLinks")?.jstr("thumbnail") ?: "").replace("http://", "https://")
                Item(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    type = "book",
                    year = v.jstr("publishedDate").take(4).toIntOrNull(),
                    score = v.jdbl("averageRating")?.let { it * 2 },
                    poster = img,
                    overview = clean(v.jstr("description")),
                    genres = cats,
                    src = "gbooks:" + o.jstr("id"),
                    episodes = v.jint("pageCount")?.takeIf { it > 0 },
                    cast = authors,
                    detailed = true,
                    added = System.currentTimeMillis()
                )
            }
        }
        val ru = try { load("&langRestrict=ru") } catch (e: Exception) { emptyList() }
        return if (ru.isNotEmpty()) ru else load("")
    }

    private fun wikiBlocking(q: String): List<Item> {
        val url = "https://${Lang.wiki}.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc(q)}" +
            "&gsrlimit=8&prop=pageimages%7Cextracts&piprop=thumbnail&pithumbsize=800&exintro=1&explaintext=1" +
            "&exlimit=max&exsentences=3&format=json&origin=*"
        val pages = JSONObject(httpCall(url)).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val list = ArrayList<Pair<Int, Item>>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val p = pages.getJSONObject(k)
            val title = p.jstr("title")
            if (title.isBlank()) continue
            list.add(
                p.optInt("index", 99) to Item(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    type = "other",
                    poster = p.optJSONObject("thumbnail")?.jstr("source") ?: "",
                    overview = p.jstr("extract").trim(),
                    src = "wiki:" + p.optInt("pageid"),
                    detailed = true,
                    added = System.currentTimeMillis()
                )
            )
        }
        return list.sortedBy { it.first }.map { it.second }
    }

    suspend fun details(item: Item, key: String): Item = withContext(Dispatchers.IO) {
        if (item.detailed) return@withContext item
        if (item.src.startsWith("shiki:")) return@withContext Shiki.details(item)
        if (!item.src.startsWith("tmdb:") || key.isBlank()) return@withContext item
        val parts = item.src.split(":")
        val mt = parts[1]
        val id = parts[2]
        val o = JSONObject(
            httpCall("$TMDB/$mt/$id?api_key=${enc(key)}&language=${Lang.tmdb}&append_to_response=videos,credits&include_video_language=ru,en")
        )
        val ga = o.optJSONArray("genres")
        val genres = if (ga == null) item.genres else
            (0 until ga.length()).map { ga.getJSONObject(it).jstr("name") }.filter { it.isNotBlank() }.joinToString(", ")
        val runtime = if (mt == "movie") o.jint("runtime") else o.optJSONArray("episode_run_time")?.optInt(0)
        val ca = o.optJSONObject("credits")?.optJSONArray("cast")
        val cast = if (ca == null) "" else
            (0 until minOf(ca.length(), 6)).map { ca.getJSONObject(it).jstr("name") }.filter { it.isNotBlank() }.joinToString(", ")
        var trailer = ""
        val vr = o.optJSONObject("videos")?.optJSONArray("results")
        if (vr != null) {
            for (i in 0 until vr.length()) {
                val v = vr.getJSONObject(i)
                if (v.jstr("site") == "YouTube" && v.jstr("type") == "Trailer") {
                    trailer = "https://www.youtube.com/watch?v=" + v.jstr("key")
                    break
                }
            }
        }
        val code = if (mt == "tv") (o.optJSONArray("origin_country")?.optString(0) ?: "")
        else (o.optJSONArray("production_countries")?.optJSONObject(0)?.jstr("iso_3166_1") ?: "")
        val seasonsLines = if (mt != "tv") "" else {
            val sa = o.optJSONArray("seasons")
            if (sa == null) "" else (0 until sa.length()).mapNotNull { i ->
                val s = sa.getJSONObject(i)
                val num = s.optInt("season_number")
                if (num <= 0) null else listOf(
                    "Сезон $num", "", "tv", s.jstr("name").ifBlank { "Сезон $num" }.replace("\t", " "),
                    s.jstr("poster_path").let { if (it.isBlank()) "" else IMG + "w185" + it },
                    s.jstr("air_date").take(4), s.optInt("episode_count").toString()
                ).joinToString("\t")
            }.joinToString("\n")
        }
        val b = o.jstr("backdrop_path")
        val ruTitle = o.jstr("title").ifBlank { o.jstr("name") }
        val orig = o.jstr("original_title").ifBlank { o.jstr("original_name") }
        item.copy(
            title = if (isRu(ruTitle)) ruTitle else item.title,
            alt = if (orig.isNotBlank() && orig != ruTitle) orig else item.alt,
            genres = genres,
            runtime = if (runtime == 0) null else runtime,
            episodes = if (mt == "tv") o.jint("number_of_episodes") else null,
            seasons = if (mt == "tv") o.jint("number_of_seasons") else null,
            country = countryName(code).ifBlank { item.country },
            cast = cast,
            trailer = trailer,
            backdrop = if (b.isBlank()) item.backdrop else IMG + "w1280" + b,
            overview = o.jstr("overview").ifBlank { item.overview },
            related = seasonsLines.ifBlank { "none" },
            detailed = true
        )
    }
}

object Tr {
    private fun chunks(s: String, max: Int): List<String> {
        val out = ArrayList<String>()
        var cur = StringBuilder()
        for (sentence in s.split(Regex("(?<=[.!?])\\s+"))) {
            if (cur.length + sentence.length + 1 > max && cur.isNotEmpty()) {
                out.add(cur.toString())
                cur = StringBuilder()
            }
            cur.append(sentence).append(' ')
        }
        if (cur.isNotBlank()) out.add(cur.toString().trim())
        return out
    }

    // Бесплатный переводчик без ключа (резервный вариант)
    fun myMemory(text: String): String {
        val parts = chunks(text.take(1800), 450)
        val sb = StringBuilder()
        for (c in parts) {
            val o = JSONObject(httpCall("https://api.mymemory.translated.net/get?q=${enc(c)}&langpair=en%7Cru"))
            val t = o.optJSONObject("responseData")?.jstr("translatedText") ?: ""
            if (t.isBlank() || t.contains("MYMEMORY", true)) return ""
            sb.append(t).append(' ')
        }
        return sb.toString().trim()
    }
}
