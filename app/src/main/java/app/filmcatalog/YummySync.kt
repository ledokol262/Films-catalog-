package app.filmcatalog

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Отправка статуса и оценки в ваши списки на YummyAnime. Пароль не сохраняется, только токен.
object YummySync {
    private const val BASE = "https://api.yani.tv"
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    var status by mutableStateOf("Не подключено")
    var connected by mutableStateOf(false)

    fun load(c: Context) {
        prefs = c.getSharedPreferences("yummy", 0)
        connected = get("token").isNotEmpty()
        if (connected) status = "Подключено"
    }

    fun get(key: String) = prefs?.getString(key, "") ?: ""
    private fun put(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
    }

    fun login(user: String, password: String, appToken: String) {
        put("app", appToken.trim())
        status = "Вхожу…"
        scope.launch {
            status = try {
                val body = JSONObject().put("login", user.trim()).put("password", password).put("need_json", true)
                val r = JSONObject(call("POST", "/profile/login", body.toString())).getJSONObject("response")
                put("token", r.getString("token"))
                connected = true
                "Подключено"
            } catch (e: Exception) {
                "Не получилось: " + e.message
            }
        }
    }

    fun disconnect() {
        put("token", "")
        connected = false
        status = "Не подключено"
    }

    fun changed(item: Item, old: Item) {
        if (!connected || item.type != "anime") return
        if (item.status == old.status && item.rating == old.rating) return
        jobs.remove(item.id)?.cancel()
        jobs[item.id] = scope.launch {
            delay(3000)
            status = try {
                val id = find(item)
                if (id == 0) "На YummyAnime не нашлось точного совпадения: " + item.title
                else {
                    // номера списков сайта: 0 смотрю, 1 в планах, 2 просмотрено
                    val list = when (item.status) { "done" -> 2; "watching" -> 0; else -> 1 }
                    call("PUT", "/anime/$id/list", JSONObject().put("list", list).put("date", System.currentTimeMillis() / 1000).toString())
                    item.rating?.let { call("PUT", "/anime/$id/rate", JSONObject().put("rate", it.toInt()).toString()) }
                    "Отправлено: " + item.title
                }
            } catch (e: Exception) {
                "Ошибка отправки: " + e.message
            }
        }
    }

    var pulled by mutableStateOf("")

    class Remote(val title: String, val year: Int?, val poster: String, val list: Int, val seen: Int, val total: Int = 0, val last: Int = 0)

    // Забираем списки и просмотренные серии с сайта
    suspend fun pull(vm: Vm, force: Boolean) {
        if (!connected) return
        val last = get("pulled").toLongOrNull() ?: 0L
        if (!force && (!Ui.autoPull || System.currentTimeMillis() - last < 3600000L)) return
        pulled = "Загружаю с YummyAnime…"
        val remote = try {
            withContext(Dispatchers.IO) { fetch() }
        } catch (e: Exception) {
            pulled = "Не получилось: " + e.message
            return
        }
        var changed = 0
        var added = 0
        for (r in remote) {
            val want = normTitle(r.title)
            val mine = vm.items.firstOrNull {
                it.type == "anime" && (normTitle(it.title) == want || normTitle(Localize.russianTitle(vm.getApplication<android.app.Application>(), it.id)) == want) && (it.year == null || r.year == null || it.year == r.year)
            }
            val total = if (r.total > 0) r.total else mine?.episodes ?: 0
            val finished = r.list == 2 || (total > 0 && r.seen >= total)
            val status = when {
                finished -> "done"
                r.list == 0 || r.seen > 0 -> "watching"
                else -> "plan"
            }
            if (mine != null) {
                // прогресс только растёт; просмотренное целиком остаётся завершённым
                val all = maxOf(total, mine.episodes ?: 0)
                val done = finished || mine.status == "done"
                val progress = if (done && all > 0) all else maxOf(mine.progress, r.seen)
                val next = if (done) "done" else if (status == "plan" || r.list == 3) mine.status else status
                val episodes = mine.episodes ?: total.takeIf { it > 0 }
                if (progress != mine.progress || next != mine.status || episodes != mine.episodes) {
                    vm.update(mine.copy(progress = progress, status = next, episodes = episodes))
                    changed++
                }
                if (done && Ui.sessions) Sessions.observe(mine.id, r.last, all)
            } else if (Ui.addRemote && r.list != 3) {
                val item = Item(
                    id = java.util.UUID.randomUUID().toString(), title = r.title, type = "anime", year = r.year,
                    poster = r.poster, status = status, progress = if (finished && total > 0) total else r.seen,
                    episodes = total.takeIf { it > 0 }
                )
                if (vm.add(item)) added++
            }
        }
        if (added > 0) vm.enrichMissing()
        put("pulled", System.currentTimeMillis().toString())
        pulled = "Обновлено: $changed, добавлено: $added"
    }

    private fun response(path: String) = JSONObject(call("GET", path)).getJSONArray("response")

    private fun fetch(): List<Remote> {
        val me = JSONObject(call("GET", "/profile")).getJSONObject("response").getInt("id")
        val found = LinkedHashMap<Int, Remote>()
        fun read(o: JSONObject, seen: Int, last: Int) {
            val id = o.optInt("anime_id")
            val old = found[id]
            val poster = o.optJSONObject("poster")?.optString("big").orEmpty()
            val list = o.optJSONObject("user")?.optJSONObject("list")?.optJSONObject("list")?.optInt("id", -1) ?: -1
            val episodes = o.optJSONObject("episodes")
            val total = episodes?.optInt("count")?.takeIf { it > 0 } ?: episodes?.optInt("aired") ?: 0
            found[id] = Remote(
                old?.title ?: o.optString("title"), old?.year ?: o.optInt("year").takeIf { it > 0 },
                old?.poster?.ifBlank { null } ?: if (poster.startsWith("//")) "https:$poster" else poster,
                if (list >= 0) list else old?.list ?: 0, maxOf(seen, old?.seen ?: 0),
                maxOf(total, old?.total ?: 0), if (last > 0) last else old?.last ?: 0
            )
        }
        val lists = response("/users/$me/lists")
        for (i in 0 until lists.length()) read(lists.getJSONObject(i), 0, 0)
        val history = response("/video/watch-history?offset=0&limit=100")
        val recent = (0 until history.length()).map { history.getJSONObject(it) }.distinctBy { it.optInt("anime_id") }
        for (h in recent) read(h, 0, 0)
        // серии смотрим у недавних и у тех, что сейчас в «Смотрю»
        val check = (recent.map { it.optInt("anime_id") } + found.filter { it.value.list == 0 }.keys).distinct().take(60)
        for (id in check) {
            val videos = response("/anime/$id/videos")
            var seen = 0
            var last = 0
            var lastDate = 0L
            for (n in 0 until videos.length()) {
                val v = videos.getJSONObject(n)
                val watched = v.optJSONObject("watched") ?: continue
                val number = v.optString("number").toIntOrNull() ?: continue
                val date = watched.optLong("date")
                if (date >= lastDate) { lastDate = date; last = number }
                val end = watched.optDouble("end_time", 0.0)
                val length = v.optDouble("duration", 0.0)
                if (length > 0 && (end >= length * 0.9 || length - end < 120)) seen = maxOf(seen, number)
            }
            val old = found[id]
            if (old != null) found[id] = Remote(old.title, old.year, old.poster, old.list, maxOf(seen, old.seen), old.total, last)
            Thread.sleep(250)
        }
        return found.values.toList()
    }

    // Адрес страницы тайтла на сайте (вход не нужен)
    fun page(title: String): String = try {
        val a = JSONObject(call("GET", "/anime?q=" + URLEncoder.encode(title, "UTF-8") + "&limit=10")).getJSONArray("response")
        val all = (0 until a.length()).map { a.getJSONObject(it) }
        val hit = all.firstOrNull { normTitle(it.optString("title")) == normTitle(title) } ?: all.firstOrNull()
        val alias = hit?.optString("anime_url").orEmpty().trim('/').substringAfterLast('/')
        if (alias.isEmpty()) "https://yummyani.me/catalog" else "https://yummyani.me/catalog/item/$alias"
    } catch (e: Exception) { "https://yummyani.me/catalog" }

    // Только точное название и тот же год, чтобы не отметить чужой тайтл
    private suspend fun find(item: Item): Int = withContext(Dispatchers.IO) {
        val known = get("id_" + item.src).toIntOrNull()
        if (known != null) return@withContext known
        val q = URLEncoder.encode(item.title, "UTF-8")
        val a: JSONArray = JSONObject(call("GET", "/anime?q=$q&limit=15")).getJSONArray("response")
        val want = normTitle(item.title)
        val hits = (0 until a.length()).map { a.getJSONObject(it) }.filter {
            normTitle(it.optString("title")) == want && (item.year == null || it.optInt("year") == item.year)
        }
        val id = if (hits.size == 1) hits[0].optInt("anime_id") else 0
        if (id != 0 && item.src.isNotBlank()) put("id_" + item.src, id.toString())
        id
    }

    private fun call(method: String, path: String, body: String? = null): String {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.requestMethod = method
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "FilmCatalog/13 (Android)")
        if (get("app").isNotBlank()) c.setRequestProperty("X-Application", get("app"))
        if (get("token").isNotBlank()) c.setRequestProperty("Authorization", "Yummy " + get("token"))
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        if (code == 202) throw Exception("сайт запросил проверку «я не робот»")
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val why = try { JSONObject(text).optString("error") } catch (e: Exception) { "" }
            throw Exception(why.ifBlank { code.toString() })
        }
        return text
    }
}

// Импорт открытого списка AniList по нику
suspend fun aniList(nick: String, type: String): List<Item> = withContext(Dispatchers.IO) {
    try {
        val query = "query(\$n:String,\$t:MediaType){MediaListCollection(userName:\$n,type:\$t){lists{entries{status progress score(format:POINT_10) " +
            "media{id idMal title{romaji english} coverImage{large} startDate{year}}}}}}"
        val body = JSONObject().put("query", query)
            .put("variables", JSONObject().put("n", nick.trim()).put("t", type.uppercase())).toString()
        val lists = JSONObject(httpCall("https://graphql.anilist.co", body))
            .getJSONObject("data").getJSONObject("MediaListCollection").getJSONArray("lists")
        (0 until lists.length()).flatMap { l ->
            val entries = lists.getJSONObject(l).getJSONArray("entries")
            (0 until entries.length()).mapNotNull { n ->
                val e = entries.getJSONObject(n)
                val state = e.optString("status")
                val m = e.getJSONObject("media")
                val mal = m.optInt("idMal")
                if (state == "DROPPED") null else Item(
                    id = java.util.UUID.randomUUID().toString(),
                    title = m.getJSONObject("title").jstr("romaji"),
                    type = type,
                    year = m.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 },
                    poster = m.optJSONObject("coverImage")?.jstr("large") ?: "",
                    rating = e.optDouble("score").takeIf { it > 0 },
                    status = when (state) { "COMPLETED", "REPEATING" -> "done"; "CURRENT" -> "watching"; else -> "plan" },
                    src = if (mal > 0) "shiki:$type:$mal" else "anilist:$type:" + m.getInt("id"),
                    progress = e.optInt("progress"),
                    alt = m.getJSONObject("title").jstr("english")
                )
            }
        }
    } catch (e: Exception) { emptyList() }
}
