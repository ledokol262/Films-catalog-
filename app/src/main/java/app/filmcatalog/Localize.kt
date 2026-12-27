package app.filmcatalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Переводит только название, описание и жанры. Постеры, прогресс и оценки не меняются.
object Localize {
    private var running = false
    private val cyr = Regex("[А-Яа-яЁё]")

    private class Words(val title: String, val overview: String, val genres: String)

    private fun prefs(c: Context) = c.getSharedPreferences("titles", 0)

    private fun cached(c: Context, lang: String, id: String): Words? = try {
        prefs(c).getString("$lang|$id", null)?.let {
            val o = JSONObject(it)
            Words(o.optString("t"), o.optString("o"), o.optString("g"))
        }
    } catch (e: Exception) { null }

    private fun remember(c: Context, lang: String, id: String, w: Words) {
        prefs(c).edit().putString("$lang|$id", JSONObject().put("t", w.title).put("o", w.overview).put("g", w.genres).toString()).apply()
    }

    // Русское название нужно, чтобы синхронизация узнавала переведённые карточки
    fun russianTitle(c: Context, id: String): String = cached(c, "ru", id)?.title ?: ""

    suspend fun run(vm: Vm, c: Context) {
        if (running) return
        val target = if (Lang.en) "en" else "ru"
        val before = prefs(c).getString("lang", "ru") ?: "ru"
        val need = vm.items.filter {
            it.src.isNotBlank() && (if (Lang.en) cyr.containsMatchIn(it.title + it.overview) else before == "en" && !cyr.containsMatchIn(it.title))
        }
        if (need.isEmpty()) {
            prefs(c).edit().putString("lang", target).apply()
            return
        }
        running = true
        try {
            vm.message = "Перевожу карточки…"
            if (Lang.en) need.forEach { remember(c, "ru", it.id, Words(it.title, it.overview, it.genres)) }
            val found = HashMap<String, Words>()
            need.forEach { item -> cached(c, target, item.id)?.let { found[item.id] = it } }
            val rest = need.filter { it.id !in found }
            withContext(Dispatchers.IO) { found.putAll(fetch(rest, vm.tmdbKey)) }
            var done = 0
            for ((id, w) in found) {
                val now = vm.items.firstOrNull { it.id == id } ?: continue
                remember(c, target, id, w)
                vm.update(
                    now.copy(
                        title = w.title.ifBlank { now.title }, overview = w.overview.ifBlank { now.overview },
                        genres = w.genres.ifBlank { now.genres }
                    )
                )
                done++
            }
            prefs(c).edit().putString("lang", target).apply()
            vm.message = "Карточки переведены: $done"
        } finally {
            running = false
        }
    }

    private fun fetch(items: List<Item>, tmdbKey: String): Map<String, Words> {
        val out = HashMap<String, Words>()
        val parts = items.groupBy { it.src.split(":").take(2).joinToString(":") }
        for (type in listOf("anime", "manga")) {
            val list = parts["shiki:$type"].orEmpty()
            list.chunked(50).forEach { chunk ->
                try {
                    val byId = chunk.associateBy { it.src.substringAfterLast(":") }
                    val ids = byId.keys.joinToString(",")
                    if (Lang.en) {
                        val query = "{Page(perPage:50){media(idMal_in:[$ids],type:${type.uppercase()}){idMal title{english romaji} description(asHtml:false) genres}}}"
                        val a = JSONObject(httpCall("https://graphql.anilist.co", JSONObject().put("query", query).toString()))
                            .getJSONObject("data").getJSONObject("Page").getJSONArray("media")
                        for (i in 0 until a.length()) {
                            val o = a.getJSONObject(i)
                            val item = byId[o.optInt("idMal").toString()] ?: continue
                            val title = o.getJSONObject("title")
                            out[item.id] = Words(
                                title.jstr("english").ifBlank { title.jstr("romaji") },
                                o.jstr("description").replace(Regex("<[^>]*>"), ""),
                                strings(o.optJSONArray("genres"))
                            )
                        }
                    } else {
                        val root = type + "s"
                        val query = "{$root(ids:\"$ids\",limit:50){id russian description genres{russian}}}"
                        val a = JSONObject(httpCall("https://shikimori.io/api/graphql", JSONObject().put("query", query).toString()))
                            .getJSONObject("data").getJSONArray(root)
                        for (i in 0 until a.length()) {
                            val o = a.getJSONObject(i)
                            val item = byId[o.getString("id")] ?: continue
                            val g = o.optJSONArray("genres")
                            out[item.id] = Words(
                                o.jstr("russian"), o.jstr("description").replace(Regex("\\[[^\\]]*\\]"), ""),
                                if (g == null) "" else (0 until g.length()).joinToString(", ") { g.getJSONObject(it).jstr("russian") }
                            )
                        }
                    }
                } catch (e: Exception) {
                }
            }
        }
        if (tmdbKey.isNotBlank()) items.filter { it.src.startsWith("tmdb:") }.take(200).forEach { item ->
            try {
                val p = item.src.split(":")
                val o = JSONObject(httpCall("https://api.themoviedb.org/3/${p[1]}/${p[2]}?api_key=$tmdbKey&language=${Lang.tmdb}", attempts = 1))
                val g = o.optJSONArray("genres")
                out[item.id] = Words(
                    o.jstr("title").ifBlank { o.jstr("name") }, o.jstr("overview"),
                    if (g == null) "" else (0 until g.length()).joinToString(", ") { g.getJSONObject(it).jstr("name") }
                )
            } catch (e: Exception) {
            }
        }
        return out
    }

    private fun strings(a: JSONArray?): String = if (a == null) "" else (0 until a.length()).joinToString(", ") { a.getString(it) }
}
