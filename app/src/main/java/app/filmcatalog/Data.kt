package app.filmcatalog

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class Item(
    val id: String,
    val title: String,
    val type: String, // movie | tv | anime | manga | book | other
    val year: Int? = null,
    val rating: Double? = null, // моя оценка
    val score: Double? = null, // публичный рейтинг
    val status: String = "plan", // plan | watching | done | inbox
    val poster: String = "",
    val backdrop: String = "",
    val overview: String = "",
    val genres: String = "",
    val src: String = "",
    val episodes: Int? = null, // серии / главы / страницы
    val progress: Int = 0,
    val runtime: Int? = null,
    val cast: String = "", // актёры или авторы
    val trailer: String = "",
    val detailed: Boolean = false,
    val added: Long = 0L,
    val country: String = "",
    val seasons: Int? = null,
    val links: String = "", // строки "название<TAB>ссылка"
    val alt: String = "", // оригинальное название
    val fav: Boolean = false,
    val note: String = "",
    val doneAt: Long = 0L,
    val tries: Int = 0,
    val pinned: Boolean = false,
    val related: String = "", // строки: связь, src, тип, название, постер, год, серии (через TAB)
    val dub: String = "",
    val kind: String = "", // для аниме: tv, movie, ova, ona, special…
    val date: String = "" // дата выхода YYYY-MM-DD
)

data class RelEntry(
    val relation: String, val src: String, val type: String, val title: String,
    val poster: String, val year: Int?, val episodes: Int?
)

fun parseRelated(s: String): List<RelEntry> = s.lines().mapNotNull { l ->
    val p = l.split("\t")
    if (p.size < 7 || p[3].isBlank()) null
    else RelEntry(p[0], p[1], p[2], p[3], p[4], p[5].toIntOrNull(), p[6].toIntOrNull())
}

data class Site(val name: String, val url: String, val kind: String) // kind: video | read | all

fun typeLabel(t: String) = when (t) {
    "anime" -> "Аниме"
    "tv" -> "Сериал"
    "manga" -> "Манга"
    "book" -> "Книга"
    "other" -> "Другое"
    else -> "Фильм"
}

fun unitLabel(t: String) = when (t) {
    "manga" -> "Глава"
    "book" -> "Страница"
    "other" -> "Часть"
    else -> "Серия"
}

fun statusName(s: String) = when (s) {
    "watching" -> "В процессе"
    "done" -> "Завершено"
    "inbox" -> "Находки"
    else -> "Хочу"
}

fun isRu(s: String): Boolean = s.isNotEmpty() && s.count { it in '\u0400'..'\u04FF' } > s.length * 0.3

fun countryName(code: String): String {
    if (code.isBlank()) return ""
    val n = Locale("", code.trim()).getDisplayCountry(Lang.locale)
    return if (n.isBlank()) code else n
}

fun seasonsLabel(n: Int): String {
    val w = when {
        n % 100 in 11..14 -> "сезонов"
        n % 10 == 1 -> "сезон"
        n % 10 in 2..4 -> "сезона"
        else -> "сезонов"
    }
    return "$n $w"
}

fun kindLabel(k: String): String? = when (k) {
    "tv" -> "ТВ"
    "movie" -> "Фильм"
    "ova" -> "OVA"
    "ona" -> "ONA"
    "special" -> "Спешл"
    "tv_special" -> "ТВ-спешл"
    "music" -> "Клип"
    "pv" -> "PV"
    "cm" -> "Реклама"
    else -> null
}

private val MONTHS = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")

// 2026-01-15 -> «15 янв 2026»
fun fmtDate(d: String): String {
    val p = d.split("-")
    if (p.size < 3) return d
    val m = p[1].toIntOrNull() ?: return d
    val day = p[2].toIntOrNull() ?: return d
    if (m !in 1..12) return d
    return "$day ${MONTHS[m - 1]} ${p[0]}"
}

// Убирает лишние скобки и кавычки по краям: «Лето когда погас свет)» -> «Лето когда погас свет»
fun cleanTitle(s: String): String {
    var t = s.trim().trim('"', '«', '»', '“', '”', ',', ';', ':', '–', '—', '-').trim()
    while (t.endsWith(")") && t.count { it == ')' } > t.count { it == '(' }) t = t.dropLast(1).trim()
    while (t.startsWith("(") && t.count { it == '(' } > t.count { it == ')' }) t = t.drop(1).trim()
    return t
}

fun normTitle(s: String): String =
    s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

fun kindGroup(t: String) = if (t == "movie" || t == "tv") "mv" else t

fun statusRank(s: String) = when (s) {
    "done" -> 3
    "watching" -> 2
    "plan" -> 1
    else -> 0
}

// Адрес поиска по сайту: либо из страницы поиска и слова, либо через Google site:
fun buildTemplate(url: String, word: String): String {
    val u = url.trim()
    if (u.contains("{q}")) return u
    val w = word.trim()
    if (!u.contains(".") && !u.contains("/")) {
        return "https://www.google.com/search?q={q}+" + java.net.URLEncoder.encode(u, "UTF-8") +
            "+%D1%81%D0%BC%D0%BE%D1%82%D1%80%D0%B5%D1%82%D1%8C+%D0%BE%D0%BD%D0%BB%D0%B0%D0%B9%D0%BD"
    }
    if (w.isNotEmpty()) {
        val variants = listOf(
            java.net.URLEncoder.encode(w, "UTF-8"),
            java.net.URLEncoder.encode(w, "UTF-8").replace("+", "%20"),
            w, w.replace(" ", "+"), w.replace(" ", "-")
        ).filter { it.isNotEmpty() }.distinct()
        for (v in variants) if (u.contains(v, ignoreCase = true)) return u.replace(v, "{q}", ignoreCase = true)
    }
    val host = try {
        android.net.Uri.parse(if (u.startsWith("http")) u else "https://$u").host ?: u
    } catch (e: Exception) {
        u
    }
    return "https://www.google.com/search?q=site:$host+{q}"
}

fun siteHost(url: String): String = try {
    android.net.Uri.parse(if (url.startsWith("http")) url else "https://$url").host?.removePrefix("www.") ?: url
} catch (e: Exception) {
    url
}

fun parseLinks(s: String): List<Pair<String, String>> = s.lines().mapNotNull { l ->
    val p = l.split("\t")
    if (p.size >= 2 && p[1].isNotBlank()) p[0] to p[1] else null
}

fun joinLinks(l: List<Pair<String, String>>): String = l.joinToString("\n") { it.first + "\t" + it.second }

// Мировые сервисы для английской версии
fun intlSites(): List<Site> = listOf(
    Site("Netflix", "https://www.netflix.com/search?q={q}", "video"),
    Site("Crunchyroll", "https://www.crunchyroll.com/search?q={q}", "anime"),
    Site("Prime Video", "https://www.primevideo.com/search/?phrase={q}", "video"),
    Site("HIDIVE", "https://www.hidive.com/search?q={q}", "anime"),
    Site("YouTube", "https://www.youtube.com/results?search_query={q}", "video"),
    Site("JustWatch", "https://www.justwatch.com/us/search?q={q}", "video"),
    Site("Goodreads", "https://www.goodreads.com/search?q={q}", "read")
)

fun defaultSites(): List<Site> = if (Lang.en) intlSites() else listOf(
    Site("AnimeGO", "https://www.google.com/search?q=site:animego.me+{q}", "anime"),
    Site("YummyAnime", "https://www.google.com/search?q=site:old.yummy-ani.me+{q}", "anime"),
    Site("Lordfilm", "https://www.google.com/search?q={q}+lordfilm+%D1%81%D0%BC%D0%BE%D1%82%D1%80%D0%B5%D1%82%D1%8C+%D0%BE%D0%BD%D0%BB%D0%B0%D0%B9%D0%BD", "film"),
    Site("JustWatch", "https://www.justwatch.com/ru/%D0%BF%D0%BE%D0%B8%D1%81%D0%BA?q={q}", "video"),
    Site("Кинопоиск", "https://www.kinopoisk.ru/index.php?kp_query={q}", "video"),
    Site("ivi", "https://www.ivi.ru/search/?q={q}", "video"),
    Site("Okko", "https://okko.tv/search/{q}", "video"),
    Site("VK Видео", "https://vk.com/video?q={q}", "video"),
    Site("Rutube", "https://rutube.ru/search/?query={q}", "video"),
    Site("YouTube", "https://www.youtube.com/results?search_query={q}", "video"),
    Site("Литрес", "https://www.litres.ru/search/?q={q}", "read"),
    Site("Google Книги", "https://www.google.com/search?tbm=bks&q={q}", "read"),
    Site("Google", "https://www.google.com/search?q={q}", "all")
)

// Подходит ли сайт к категории тайтла
fun siteMatches(s: Site, t: String): Boolean = when (s.kind) {
    "video" -> t == "movie" || t == "tv" || t == "anime"
    "anime" -> t == "anime"
    "film" -> t == "movie" || t == "tv"
    "read" -> t == "manga" || t == "book"
    else -> true
}

// Увеличивает качество ссылок на картинки популярных источников
fun sharpUrl(url: String, hi: Boolean): String = when {
    url.contains("image.tmdb.org/t/p/") && !url.contains("/w1280/") && !url.contains("/original/") ->
        url.replace(Regex("/t/p/w\\d+/"), if (hi) "/t/p/w780/" else "/t/p/w500/")
    url.contains("anilist.co") && url.contains("/large/") -> url.replace("/large/", "/extraLarge/")
    url.contains("books.google") || url.contains("googleusercontent") ->
        url.replace(Regex("zoom=\\d"), if (hi) "zoom=3" else "zoom=2").replace("&edge=curl", "")
    else -> url
}

internal fun JSONObject.jstr(k: String): String = if (isNull(k)) "" else optString(k)
internal fun JSONObject.jint(k: String): Int? = if (isNull(k)) null else optInt(k)
internal fun JSONObject.jdbl(k: String): Double? = if (isNull(k)) null else optDouble(k)

object Store {
    private fun file(c: Context) = File(c.filesDir, "catalog.json")

    fun toJson(items: List<Item>): String {
        val a = JSONArray()
        items.forEach { i ->
            val o = JSONObject()
            o.put("id", i.id)
            o.put("title", i.title)
            o.put("type", i.type)
            o.put("year", i.year ?: JSONObject.NULL)
            o.put("rating", i.rating ?: JSONObject.NULL)
            o.put("score", i.score ?: JSONObject.NULL)
            o.put("status", i.status)
            o.put("poster", i.poster)
            o.put("backdrop", i.backdrop)
            o.put("overview", i.overview)
            o.put("genres", i.genres)
            o.put("src", i.src)
            o.put("episodes", i.episodes ?: JSONObject.NULL)
            o.put("progress", i.progress)
            o.put("runtime", i.runtime ?: JSONObject.NULL)
            o.put("cast", i.cast)
            o.put("trailer", i.trailer)
            o.put("detailed", i.detailed)
            o.put("added", i.added)
            o.put("country", i.country)
            o.put("seasons", i.seasons ?: JSONObject.NULL)
            o.put("links", i.links)
            o.put("alt", i.alt)
            o.put("fav", i.fav)
            o.put("note", i.note)
            o.put("doneAt", i.doneAt)
            o.put("tries", i.tries)
            o.put("pinned", i.pinned)
            o.put("related", i.related)
            o.put("dub", i.dub)
            o.put("kind", i.kind)
            o.put("date", i.date)
            a.put(o)
        }
        return a.toString()
    }

    fun fromJson(s: String): List<Item> {
        val a = JSONArray(s)
        return (0 until a.length()).map { n ->
            val o = a.getJSONObject(n)
            Item(
                id = o.getString("id"),
                title = o.jstr("title"),
                type = o.jstr("type").ifBlank { "movie" },
                year = o.jint("year"),
                rating = o.jdbl("rating"),
                score = o.jdbl("score"),
                status = o.jstr("status").ifBlank { "plan" },
                poster = o.jstr("poster"),
                backdrop = o.jstr("backdrop"),
                overview = o.jstr("overview"),
                genres = o.jstr("genres"),
                src = o.jstr("src"),
                episodes = o.jint("episodes"),
                progress = o.optInt("progress", 0),
                runtime = o.jint("runtime"),
                cast = o.jstr("cast"),
                trailer = o.jstr("trailer"),
                detailed = o.optBoolean("detailed", false),
                added = o.optLong("added", 0L),
                country = o.jstr("country"),
                seasons = o.jint("seasons"),
                links = o.jstr("links"),
                alt = o.jstr("alt"),
                fav = o.optBoolean("fav", false),
                note = o.jstr("note"),
                doneAt = o.optLong("doneAt", 0L),
                tries = o.optInt("tries", 0),
                pinned = o.optBoolean("pinned", false),
                related = o.jstr("related"),
                dub = o.jstr("dub"),
                kind = o.jstr("kind"),
                date = o.jstr("date")
            )
        }
    }

    fun load(c: Context): List<Item> = try {
        fromJson(file(c).readText())
    } catch (e: Exception) {
        emptyList()
    }

    fun save(c: Context, items: List<Item>) {
        try {
            val tmp = File(c.filesDir, "catalog.tmp")
            tmp.writeText(toJson(items))
            tmp.renameTo(file(c))
            ContinueWidget.refresh(c)
        } catch (e: Exception) {
        }
    }
}

// Сайт, выбранный пользователем для категории, иначе первый подходящий
fun primarySite(sites: List<Site>, type: String): Site? {
    val fit = sites.filter { siteMatches(it, type) }
    return fit.firstOrNull { it.name == Ui.defaults[type] } ?: fit.firstOrNull()
}
