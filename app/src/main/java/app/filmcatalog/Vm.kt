package app.filmcatalog

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SharedWatch(val id: String?, val title: String, val episode: Int?, val url: String)

class Vm(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val prefs = ctx.getSharedPreferences("p", 0)

    val items = mutableStateListOf<Item>().also { it.addAll(Store.load(ctx)) }
    val sites = mutableStateListOf<Site>().also { it.addAll(loadSites()) }
    val navStack = mutableStateListOf<String>()
    val history = mutableStateListOf<String>().also {
        it.addAll((prefs.getString("hist", "") ?: "").split("\n").filter { s -> s.isNotBlank() })
    }

    var tmdbKey by mutableStateOf(prefs.getString("tmdb", "") ?: "")
    var aiKey by mutableStateOf(prefs.getString("ai", "") ?: "")
    var aiModel by mutableStateOf(prefs.getString("model", "gemini-3.6-flash") ?: "gemini-3.6-flash")
    var theme by mutableStateOf(prefs.getString("theme", "dark") ?: "dark")
    var accent by mutableStateOf(prefs.getString("accent", "violet") ?: "violet")
    var viewMode by mutableStateOf(prefs.getString("view", "grid") ?: "grid")
    var scanShots by mutableStateOf(prefs.getBoolean("shots", true))
    var useAlbum by mutableStateOf(prefs.getBoolean("useAlbum", false))
    var scanAlbum by mutableStateOf(prefs.getString("album", "") ?: "")
    var scanLimit by mutableStateOf(prefs.getInt("scanLimit", 40))
    var browser by mutableStateOf(prefs.getString("browser", "brave") ?: "brave")
    var glass by mutableStateOf(prefs.getInt("glass", 2)) // 0 выкл, 1-3 сила эффекта
    var cardSize by mutableStateOf(prefs.getInt("cardSize", 140))
    var showBadges by mutableStateOf(prefs.getBoolean("badges", true))
    var startTab by mutableStateOf(prefs.getString("startTab", "catalog") ?: "catalog")
    var dubPref by mutableStateOf(prefs.getString("dubPref", "") ?: "")
    var design by mutableStateOf(prefs.getString("design", "glass") ?: "glass")
    var dynamicColors by mutableStateOf(prefs.getBoolean("dynamic", false))
    var haptics by mutableStateOf(prefs.getBoolean("haptics", true))

    // новинки
    var discoverCat by mutableStateOf("movie")
    val discover = mutableStateMapOf<String, List<Pair<String, List<Item>>>>()
    var discoverLoading by mutableStateOf(false)
    var discoverErr by mutableStateOf<String?>(null)
    private val discoverAt = HashMap<String, Long>()
    var discoverSort by mutableStateOf("pop")
    var discoverHideAdded by mutableStateOf(true)
    var discoverGrid by mutableStateOf(false)
    var discoverMin by mutableStateOf(0)

    // отслеживание просмотра
    private var pendingWatch: String? = null
    private var pendingAt = 0L
    var watchPrompt by mutableStateOf<String?>(null)
    var shared by mutableStateOf<SharedWatch?>(null)

    val browserPkg: String
        get() = when (browser) {
            "brave" -> "com.brave.browser"
            "chrome" -> "com.android.chrome"
            "firefox" -> "org.mozilla.firefox"
            "edge" -> "com.microsoft.emmx"
            "yandex" -> "com.yandex.browser"
            else -> ""
        }

    var incoming by mutableStateOf<String?>(null)
    var showAdd by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf(0)
    var scanning by mutableStateOf(false)
    var scanDone by mutableStateOf(0)
    var scanTotal by mutableStateOf(0)
    var showFilters by mutableStateOf(false)

    // состояние экранов хранится здесь, чтобы не сбрасываться при смене вкладок
    var fQ by mutableStateOf("")
    var fType by mutableStateOf("all")
    var fStatus by mutableStateOf("all")
    var fGenre by mutableStateOf("")
    var fCountry by mutableStateOf("")
    var fSort by mutableStateOf("added")
    var fGroup by mutableStateOf("none")

    var searchQ by mutableStateOf("")
    var searchType by mutableStateOf("all")
    var searchResults by mutableStateOf<List<Item>>(emptyList())
    var searchErr by mutableStateOf<String?>(null)
    var searchLoading by mutableStateOf(false)
    var searchKey = ""

    private var saveJob: Job? = null
    private var enriching = false
    private val tried = HashSet<String>()
    private val nmemo = HashMap<String, String>()
    private val lead = Regex("^\\s*(?:[-–—•*☐☑✓✔]|\\[[ xX]?\\]|\\d{1,3}[.)])\\s*")
    private val yearRe = Regex("\\((\\d{4})\\)\\s*$")

    init {
        fixLegacy()
        viewModelScope.launch {
            delay(1500)
            enrichMissing()
        }
    }

    // ---------- настройки и сайты ----------

    fun savePrefs() {
        prefs.edit().putString("tmdb", tmdbKey).putString("ai", aiKey).putString("model", aiModel)
            .putString("theme", theme).putString("accent", accent).putString("view", viewMode)
            .putBoolean("shots", scanShots).putBoolean("useAlbum", useAlbum).putString("album", scanAlbum).putInt("scanLimit", scanLimit)
            .putString("browser", browser).putInt("glass", glass).putInt("cardSize", cardSize)
            .putBoolean("badges", showBadges).putString("startTab", startTab).putString("dubPref", dubPref)
            .putString("design", design).putBoolean("dynamic", dynamicColors).putBoolean("haptics", haptics).apply()
    }

    private fun loadSites(): List<Site> {
        Lang.load(ctx)
        if (Lang.en) {
            val saved = prefs.getString("sites_en", null) ?: return defaultSites().toMutableList()
            return try {
                val a = JSONArray(saved)
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    Site(o.getString("n"), o.getString("u"), o.optString("k", "video"))
                }.toMutableList()
            } catch (e: Exception) { defaultSites().toMutableList() }
        }
        val list: MutableList<Site> = try {
            val s = prefs.getString("sites", null)
            if (s == null) defaultSites().toMutableList() else {
                val a = JSONArray(s)
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    Site(o.jstr("n"), o.jstr("u"), o.jstr("k").ifBlank { "all" })
                }.toMutableList()
            }
        } catch (e: Exception) {
            defaultSites().toMutableList()
        }
        // версия 2: добавляем AnimeGO и YummyAnime в начало списка
        if (prefs.getInt("sitesV", 0) < 2) {
            defaultSites().filter { it.name == "AnimeGO" || it.name == "YummyAnime" }.reversed().forEach { w ->
                if (list.none { it.name == w.name }) list.add(0, w)
            }
            val a = JSONArray()
            list.forEach { a.put(JSONObject().put("n", it.name).put("u", it.url).put("k", it.kind)) }
            prefs.edit().putInt("sitesV", 2).putString("sites", a.toString()).apply()
        }
        // версия 3: тип сайтов (аниме / фильмы), Lordfilm и VK Видео
        if (prefs.getInt("sitesV", 0) < 3) {
            for (i in list.indices) {
                val s = list[i]
                if (s.name == "AnimeGO" || s.name == "YummyAnime") list[i] = s.copy(kind = "anime")
            }
            defaultSites().filter { it.name == "Lordfilm" || it.name == "VK Видео" }.forEach { w ->
                if (list.none { it.name == w.name }) {
                    val at = list.indexOfFirst { it.kind != "anime" }.let { if (it < 0) list.size else it }
                    list.add(at, w)
                }
            }
            val a = JSONArray()
            list.forEach { a.put(JSONObject().put("n", it.name).put("u", it.url).put("k", it.kind)) }
            prefs.edit().putInt("sitesV", 3).putString("sites", a.toString()).apply()
        }
        return list
    }

    fun reloadSites() {
        val fresh = loadSites()
        sites.clear()
        sites.addAll(fresh)
    }

    private fun saveSites() {
        val a = JSONArray()
        sites.forEach { a.put(JSONObject().put("n", it.name).put("u", it.url).put("k", it.kind)) }
        prefs.edit().putString(if (Lang.en) "sites_en" else "sites", a.toString()).apply()
    }

    // Добавляет сайт: сама ищет адрес поиска, иначе ищет через Google
    fun addSiteAuto(name: String, url: String, word: String, kind: String) {
        val u = url.trim()
        if (u.isEmpty()) return
        viewModelScope.launch {
            var tpl: String
            val how: String
            val isName = !u.contains(".") && !u.contains("/") && !u.contains("{q}")
            if (u.contains("{q}")) {
                tpl = u
                how = "по вашему адресу"
            } else if (isName) {
                tpl = buildTemplate(u, "")
                how = "поиск через Google по названию сайта"
            } else if (word.isNotBlank()) {
                tpl = buildTemplate(u, word)
                how = if (tpl.contains("google.com/search")) "поиск через Google по сайту" else "прямой поиск по сайту"
            } else {
                val d = try { Api.detectSearch(u) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                if (d != null) {
                    tpl = d
                    how = "найден поиск самого сайта"
                } else {
                    tpl = buildTemplate(u, "")
                    how = "поиск через Google по сайту"
                }
            }
            addSite(Site(name.trim().ifBlank { if (isName) u else siteHost(u) }, tpl, kind))
            message = "Сайт добавлен ($how)"
        }
    }

    // Пробует заменить поиск через Google на прямой поиск сайта
    fun redetectSite(i: Int) {
        val s = sites.getOrNull(i) ?: return
        val host = Regex("site:([^+&]+)").find(s.url)?.groupValues?.get(1) ?: siteHost(s.url)
        viewModelScope.launch {
            val d = try { Api.detectSearch(host) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (d != null && i in sites.indices) {
                sites[i] = sites[i].copy(url = d)
                saveSites()
                message = "Найден прямой поиск: " + s.name
            } else {
                message = "Не удалось определить поиск сайта «${s.name}», остаётся Google"
            }
        }
    }

    fun addSite(s: Site) {
        sites.add(0, s) // новый сайт становится основным
        saveSites()
    }

    fun removeSite(i: Int) {
        if (i in sites.indices) {
            sites.removeAt(i)
            saveSites()
        }
    }

    fun siteToTop(i: Int) {
        if (i in sites.indices) {
            val s = sites.removeAt(i)
            sites.add(0, s)
            saveSites()
        }
    }

    fun resetSites() {
        sites.clear()
        sites.addAll(defaultSites())
        saveSites()
    }

    // В пути адреса пробел должен быть %20, в параметрах запроса можно +
    fun siteUrl(s: Site, it: Item): String {
        val google = s.url.contains("google.com/search")
        val link = when {
            google && s.url.contains("animego") -> "https://animego.me/search/all?q={q}"
            google && s.url.contains("yummy") -> "https://yummyani.me/catalog?q={q}"
            else -> s.url
        }
        val qPos = link.indexOf('?')
        fun e(v: String, tag: String): String {
            val at = link.indexOf(tag)
            val enc0 = enc(v)
            return if (at in 0 until (if (qPos < 0) Int.MAX_VALUE else qPos)) enc0.replace("+", "%20") else enc0
        }
        return link.replace("{q}", e(it.title, "{q}")).replace("{o}", e(it.alt.ifBlank { it.title }, "{o}"))
    }

    fun loadDiscover(cat: String, force: Boolean) {
        val last = discoverAt[cat] ?: 0L
        if (!force && discover.containsKey(cat) && System.currentTimeMillis() - last < 3600000) return
        viewModelScope.launch {
            discoverLoading = true
            discoverErr = null
            try {
                val r = Api.discover(cat, tmdbKey)
                discover[cat] = r
                discoverAt[cat] = System.currentTimeMillis()
                if (r.isEmpty()) discoverErr = "Не удалось загрузить новинки. Проверьте интернет и попробуйте ещё раз."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                discoverErr = e.message ?: "Ошибка сети"
            }
            discoverLoading = false
        }
    }

    // Запоминаем, что открыли просмотр: при возвращении в приложение спросим об отметке
    fun markOpened(id: String) {

        pendingWatch = id
        pendingAt = System.currentTimeMillis()
    }

    fun onReturn() {
        val id = pendingWatch ?: return
        pendingWatch = null
        if (System.currentTimeMillis() - pendingAt > 90000 && items.any { it.id == id }) watchPrompt = id
    }

    fun setProgress(id: String, p: Int) {
        val cur = items.firstOrNull { it.id == id } ?: return
        bump(id, p - cur.progress)
    }

    // Ссылка, отправленная из браузера через «Поделиться»: ищем тайтл и номер серии
    fun handleShared(text: String) {
        val url = Regex("https?://\\S+").find(text)?.value
        if (url == null) {
            incoming = text
            return
        }
        val before = normTitle(text.replace(url, ""))
        val m = items.filter { it.status != "inbox" }.filter {
            val a = n(it.title)
            val b = n(it.alt)
            (a.length >= 3 && before.contains(a)) || (b.length >= 3 && before.contains(b))
        }.maxByOrNull { maxOf(n(it.title).length, n(it.alt).length) }
        val ep = Regex(
            "(?:серия|серии|эпизод|episode|ep\\.?|эп\\.?)\\s*(\\d{1,4})|(\\d{1,4})\\s*(?:серия|эпизод|episode|эп\\.?)",
            RegexOption.IGNORE_CASE
        ).find(text)?.let { r -> r.groupValues[1].ifBlank { r.groupValues[2] } }?.toIntOrNull()
        shared = SharedWatch(m?.id, m?.title ?: "", ep, url)
    }

    fun applyShared(id: String, ep: Int?, url: String) {
        val cur = items.firstOrNull { it.id == id } ?: return
        if (ep != null) setProgress(id, maxOf(cur.progress, ep)) else bump(id, 1)
        val now = items.firstOrNull { it.id == id } ?: return
        if (parseLinks(now.links).none { it.second == url }) addLink(id, "Страница просмотра", url)
        message = "Отмечено: " + cur.title
    }

    fun togglePin(id: String) {
        items.firstOrNull { it.id == id }?.let { update(it.copy(pinned = !it.pinned)) }
    }

    fun addHistory(q: String) {
        val t = q.trim()
        if (t.length < 2) return
        history.remove(t)
        history.add(0, t)
        while (history.size > 10) history.removeAt(history.lastIndex)
        prefs.edit().putString("hist", history.joinToString("\n")).apply()
    }

    fun clearHistory() {
        history.clear()
        prefs.edit().remove("hist").apply()
    }

    fun openRelated(r: RelEntry): String? {
        if (r.src.isBlank()) return null
        items.firstOrNull { it.src == r.src }?.let { return it.id }
        val x = Item(
            UUID.randomUUID().toString(), r.title, r.type, r.year, poster = r.poster, src = r.src,
            episodes = r.episodes, detailed = false, added = System.currentTimeMillis()
        )
        findDup(x)?.let { return it.id }
        items.add(x)
        persist()
        loadDetails(x.id)
        return x.id
    }

    fun suggestDub(id: String) {
        val cur = items.firstOrNull { it.id == id } ?: return
        if (aiKey.isBlank()) {
            message = "Добавьте ключ Gemini в настройках (⚙)"
            return
        }
        viewModelScope.launch {
            busy += 1
            try {
                val t = withContext(Dispatchers.IO) { Ai.dub(cur, dubPref, aiKey, aiModel) }
                if (t.isBlank()) message = "ИИ не смог подобрать озвучку, попробуйте позже"
                else items.firstOrNull { it.id == id }?.let { update(it.copy(dub = t)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Ошибка ИИ"
            } finally {
                busy -= 1
            }
        }
    }

    // ---------- каталог ----------

    private fun persist() {
        saveJob?.cancel()
        val snap = items.toList()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(150)
            Store.save(ctx, snap)
        }
    }

    private fun n(s: String): String = nmemo.getOrPut(s) { normTitle(s) }

    private fun findDup(i: Item): Item? {
        val a = n(i.title)
        val b = n(i.alt)
        val g = kindGroup(i.type)
        return items.firstOrNull { e ->
            (i.src.isNotBlank() && e.src == i.src) ||
                (kindGroup(e.type) == g && (
                    (a.isNotEmpty() && (n(e.title) == a || n(e.alt) == a)) ||
                        (b.isNotEmpty() && (n(e.title) == b || n(e.alt) == b))))
        }
    }

    fun has(i: Item): Boolean = findDup(i) != null

    fun add(i: Item): Boolean {
        if (has(i)) return false
        items.add(i.copy(added = System.currentTimeMillis()))
        persist()
        return true
    }

    fun update(i: Item) {
        val ix = items.indexOfFirst { it.id == i.id }
        if (ix >= 0) {
            val old = items[ix]
            val x = if (i.status == "done" && old.status != "done") i.copy(doneAt = System.currentTimeMillis()) else i
            items[ix] = x
            persist()
            if (x.progress != old.progress || x.status != old.status || x.rating != old.rating) ShikiSync.changed(x)
            YummySync.changed(x, old)
        }
    }

    fun remove(id: String) {
        items.removeAll { it.id == id }
        persist()
    }

    fun setStatus(id: String, st: String) {
        val cur = items.firstOrNull { it.id == id } ?: return
        update(cur.copy(status = st, progress = if (st == "done") (cur.episodes ?: cur.progress) else cur.progress))
    }

    fun toggleFav(id: String) {
        items.firstOrNull { it.id == id }?.let { update(it.copy(fav = !it.fav)) }
    }

    fun bump(id: String, d: Int = 1) {
        val cur = items.firstOrNull { it.id == id } ?: return
        val t = cur.episodes
        val np = if (t != null) (cur.progress + d).coerceIn(0, t) else (cur.progress + d).coerceAtLeast(0)
        val st = when {
            t != null && t > 0 && np >= t -> "done"
            np > 0 && cur.status == "plan" -> "watching"
            else -> cur.status
        }
        update(cur.copy(progress = np, status = st))
        if (np > cur.progress) Diary.add(cur.title + " — " + np + (if (st == "done") " (завершено)" else ""))
    }

    fun accept(id: String) {
        items.firstOrNull { it.id == id }?.let { update(it.copy(status = "plan", added = System.currentTimeMillis())) }
    }

    fun acceptAll() {
        items.filter { it.status == "inbox" }.forEach { update(it.copy(status = "plan")) }
    }

    fun addLink(id: String, name: String, url: String) {
        val cur = items.firstOrNull { it.id == id } ?: return
        update(cur.copy(links = joinLinks(parseLinks(cur.links) + (name.trim() to url.trim()))))
    }

    fun removeLink(id: String, idx: Int) {
        val cur = items.firstOrNull { it.id == id } ?: return
        val l = parseLinks(cur.links).toMutableList()
        if (idx in l.indices) {
            l.removeAt(idx)
            update(cur.copy(links = joinLinks(l)))
        }
    }

    fun rename(id: String, title: String, poster: String, relink: Boolean) {
        val cur = items.firstOrNull { it.id == id } ?: return
        val t = title.trim()
        if (t.isEmpty()) return
        var x = cur.copy(title = t, tries = 0)
        if (poster.isNotBlank()) x = x.copy(poster = poster.trim())
        if (relink) {
            x = x.copy(src = "", detailed = false, alt = "", poster = if (poster.isNotBlank()) poster.trim() else "", backdrop = "")
        }
        update(x)
        if (relink) loadDetails(id, true)
    }

    fun addCustom(title: String, type: String, year: Int?, poster: String, link: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        val x = Item(
            id = UUID.randomUUID().toString(), title = t, type = type, year = year,
            poster = poster.trim(), links = if (link.isBlank()) "" else "Ссылка\t" + link.trim()
        )
        if (!add(x)) {
            message = "Такая карточка уже есть"
            return
        }
        loadDetails(x.id)
    }

    fun exportJson(): String = Store.toJson(items.toList())

    fun importJson(s: String) {
        try {
            var c = 0
            Store.fromJson(s).forEach { if (add(it)) c++ }
            message = "Импортировано: $c"
        } catch (e: Exception) {
            message = "Не удалось прочитать файл копии"
        }
    }

    private fun mergeInto(a: Item, b: Item): Item {
        val links = (parseLinks(a.links) + parseLinks(b.links)).distinctBy { it.second }
        return a.copy(
            rating = a.rating ?: b.rating,
            progress = maxOf(a.progress, b.progress),
            status = if (statusRank(b.status) > statusRank(a.status)) b.status else a.status,
            fav = a.fav || b.fav,
            pinned = a.pinned || b.pinned,
            dub = a.dub.ifBlank { b.dub },
            poster = a.poster.ifBlank { b.poster },
            overview = a.overview.ifBlank { b.overview },
            note = a.note.ifBlank { b.note },
            links = joinLinks(links),
            doneAt = maxOf(a.doneAt, b.doneAt)
        )
    }

    fun mergeDuplicates() {
        val out = ArrayList<Item>()
        val bySrc = HashMap<String, Int>()
        val byName = HashMap<String, Int>()
        var removed = 0
        for (x in items.toList()) {
            val keys = listOf(x.title, x.alt).map { n(it) }.filter { it.isNotEmpty() }.map { kindGroup(x.type) + ":" + it }
            var at = -1
            if (x.src.isNotBlank()) at = bySrc[x.src] ?: -1
            if (at < 0) {
                for (k in keys) {
                    val v = byName[k]
                    if (v != null) {
                        at = v
                        break
                    }
                }
            }
            if (at >= 0) {
                out[at] = mergeInto(out[at], x)
                removed++
            } else {
                out.add(x)
                val i = out.size - 1
                if (x.src.isNotBlank()) bySrc[x.src] = i
                keys.forEach { byName[it] = i }
            }
        }
        if (removed > 0) {
            items.clear()
            items.addAll(out)
            persist()
        }
        message = if (removed > 0) "Объединено дубликатов: $removed" else "Дубликатов не найдено"
    }

    // ---------- поиск данных ----------

    private suspend fun resolveOne(q: String, c: Cand): Item? {
        val hits = try {
            when (c.type) {
                "anime", "manga", "book", "other" -> Api.search(q, c.type, tmdbKey)
                else -> if (tmdbKey.isBlank()) emptyList() else Api.searchTmdb(q, tmdbKey)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        return pickBest(hits, c)
    }

    // Выбирает лучший результат: сходство названия, тип, год, вид релиза и популярность
    private fun pickBest(hits: List<Item>, c: Cand): Item? {
        if (hits.isEmpty()) return null
        val qs = listOf(c.title, c.ru, c.orig, aliasOf(c.title)).map { n(it) }.filter { it.isNotEmpty() }
        val cyr = listOf(c.title, c.ru).any { isRu(it) }
        var best: Item? = null
        var bestScore = -1e9
        var bestSim = 0.0
        hits.forEachIndexed { idx, h ->
            val names = listOf(h.title, h.alt).map { n(it) }.filter { it.isNotEmpty() }
            var sim = 0.0
            for (q in qs) for (nm in names) {
                val v = when {
                    nm == q -> 100.0
                    minOf(nm.length, q.length) >= 4 && (nm.contains(q) || q.contains(nm)) ->
                        30.0 + 40.0 * minOf(nm.length, q.length).toDouble() / maxOf(nm.length, q.length)
                    else -> dice(q, nm).let { if (it >= 0.6) it * 65.0 else 0.0 }
                }
                if (v > sim) sim = v
            }
            var s = sim
            if (h.type == c.type) s += 8.0
            val cy = c.year
            val hy = h.year
            if (cy != null && hy != null) {
                s += when (kotlin.math.abs(cy - hy)) {
                    0 -> 25.0
                    1 -> 8.0
                    else -> -4.0
                }
            }
            s -= when (h.kind) {
                "music", "pv", "cm" -> 35.0
                "special", "tv_special" -> 8.0
                else -> 0.0
            }
            if (h.kind == "tv") s += 6.0
            if (c.title.none { it.isDigit() } && Regex("\\s([2-9]|ii|iii)\\b|сезон|season").containsMatchIn(h.title.lowercase())) s -= 15.0
            s -= idx * 1.2
            if (s > bestScore) {
                bestScore = s
                best = h
                bestSim = sim
            }
        }
        // русский запрос без похожего названия: скорее всего, это другой тайтл
        if (cyr && bestSim < 30.0) return null
        if (c.type == "book" && bestSim < 70.0) return null
        return best
    }

    // Выбор варианта вручную: заменяет привязку карточки, сохраняя статус, оценку и заметки
    fun applyRelink(id: String, h: Item) {
        val cur = items.firstOrNull { it.id == id } ?: return
        update(
            cur.copy(
                type = h.type, title = h.title.ifBlank { cur.title }, alt = h.alt, src = h.src,
                poster = h.poster, backdrop = h.backdrop, overview = h.overview, genres = h.genres,
                year = h.year, score = h.score, episodes = h.episodes, runtime = h.runtime, cast = h.cast,
                trailer = h.trailer, country = h.country, seasons = h.seasons, kind = h.kind, date = h.date,
                related = "", detailed = h.detailed, tries = 0
            )
        )
        loadDetails(id, true)
    }

    // Старые ошибки: карточки, ошибочно привязанные к статьям Википедии, ищем заново
    private fun fixLegacy() {
        var changed = false
        for (i in items.indices) {
            val x = items[i]
            if (x.src.startsWith("wiki:") && x.type != "other" && x.type != "book") {
                items[i] = x.copy(src = "", detailed = false, overview = "", poster = "", backdrop = "", genres = "", tries = 0)
                changed = true
            }
        }
        run {
            for (i in items.indices) if (items[i].tries > 0) {
                items[i] = items[i].copy(tries = 0)
                changed = true
            }
            prefs.edit().putInt("fixV", 1).apply()
        }
        if (!prefs.getBoolean("books2", false)) {
            for (i in items.indices) {
                val p = items[i].poster
                if (items[i].type == "book" && (p.contains("books.google") || p.contains("openlibrary") || p.contains("googleusercontent"))) {
                    items[i] = items[i].copy(poster = "", tries = 0); changed = true
                }
            }
            prefs.edit().putBoolean("books2", true).apply()
        }
        PosterFix.save = { id, url -> items.firstOrNull { it.id == id }?.let { update(it.copy(poster = url)) } }
        for (i in items.indices) if (wrongAlias(items[i])) {
            items[i] = items[i].copy(src = "", alt = "", poster = "", backdrop = "", overview = "", genres = "",
                year = null, score = null, episodes = null, runtime = null, detailed = false, tries = 0, cast = "", related = "", kind = "", date = "")
            changed = true
        }
        for (i in items.indices) if (items[i].poster.contains("/missing_")) {
            items[i] = items[i].copy(poster = "", tries = 0)
            changed = true
        }
        if (changed) persist()
    }

    private fun similar(a: String, b: String): Boolean {
        val x = n(a)
        val y = n(b)
        return x.isNotEmpty() && y.isNotEmpty() && (y.contains(x) || x.contains(y))
    }

    private suspend fun resolve(c: Cand): Item? {
        for (q in listOf(aliasOf(c.title), c.title, c.ru, c.orig).filter { it.isNotBlank() }.distinct()) {
            val r = resolveOne(q, c)
            if (r != null) return r
        }
        if (c.type != "other" && c.type != "book") return null
        val w = try {
            Api.wiki(c.title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        return w.firstOrNull { similar(it.title, c.title) }?.copy(type = c.type)
    }

    private fun existsByName(c: Cand): Boolean {
        val g = kindGroup(c.type)
        val keys = listOf(c.title, c.ru, c.orig).map { n(it) }.filter { it.isNotEmpty() }
        return items.any { e ->
            kindGroup(e.type) == g && keys.any { k -> n(e.title) == k || n(e.alt) == k }
        }
    }

    private fun addResolved(c: Cand, r: Item?, status: String): Boolean {
        var base = r ?: Item(
            UUID.randomUUID().toString(), c.ru.ifBlank { c.title }, c.type, c.year,
            alt = if (c.ru.isNotBlank()) c.orig else ""
        )
        if (!isRu(base.title) && c.ru.isNotBlank()) {
            base = base.copy(title = c.ru, alt = base.alt.ifBlank { base.title })
        }
        return add(base.copy(status = status, added = System.currentTimeMillis()))
    }

    private suspend fun addCands(cands: List<Cand>, status: String): Int {
        val seen = HashSet<String>()
        val todo = cands.filter { c ->
            val k = n(c.title)
            k.isNotEmpty() && seen.add(k) && !existsByName(c)
        }
        if (todo.isEmpty()) return 0
        val sem = Semaphore(3)
        val resolved = coroutineScope {
            todo.map { c -> async { sem.withPermit { c to resolve(c) } } }.awaitAll()
        }
        var count = 0
        for ((c, r) in resolved) if (addResolved(c, r, status)) count++
        return count
    }

    private suspend fun enrich(id: String, force: Boolean) {
        var cur = items.firstOrNull { it.id == id } ?: return
        if (force) cur = cur.copy(tries = 0)
        var expect = cur.src
        // не затираем то, что пользователь изменил, пока шла загрузка
        fun save(x: Item) {
            val now = items.firstOrNull { it.id == id } ?: return
            if (now.src != expect) return
            update(x.copy(status = now.status, progress = now.progress, rating = now.rating, fav = now.fav,
                pinned = now.pinned, note = now.note, dub = now.dub, links = now.links, added = now.added, doneAt = now.doneAt))
            expect = x.src
        }
        if (cur.src.isBlank()) {
            var r = resolve(Cand(cur.title, cur.type, cur.year, orig = cur.alt))
            if (r == null && aiKey.isNotBlank() && cur.tries == 0) {
                val guess = try {
                    withContext(Dispatchers.IO) { Ai.identify(cur.title, cur.type, aiKey, aiModel) }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                if (guess != null) r = resolve(guess)
            }
            if (r == null) {
                save(cur.copy(tries = cur.tries + 1))
                return
            }
            val keepType = cur.type in listOf("anime", "manga", "book", "other")
            cur = cur.copy(
                type = if (keepType) cur.type else r.type,
                title = if (isRu(r.title) && (normTitle(r.title) == normTitle(cur.title) || !isRu(cur.title))) r.title else cur.title,
                alt = cur.alt.ifBlank { if (r.title != cur.title) r.title.takeIf { !isRu(it) } ?: r.alt else r.alt },
                src = r.src, year = cur.year ?: r.year, score = r.score,
                poster = cur.poster.ifBlank { r.poster },
                backdrop = r.backdrop, overview = r.overview, genres = r.genres,
                episodes = r.episodes, trailer = r.trailer, cast = r.cast,
                country = r.country, seasons = r.seasons, detailed = r.detailed, tries = 0
            )
            save(cur)
        } else if (cur.type in listOf("anime", "manga") && !isRu(cur.title) && !cur.src.startsWith("shiki:")) {
            // старая карточка с английским названием: ищем русское
            val r = Api.shikiBest(cur.alt.ifBlank { cur.title }, cur.type == "manga")
            if (r != null) {
                cur = cur.copy(
                    alt = cur.title, title = r.title, src = r.src, poster = cur.poster.ifBlank { r.poster },
                    year = cur.year ?: r.year, score = r.score ?: cur.score, detailed = false, tries = 0
                )
                save(cur)
            } else if (force) {
                save(cur.copy(tries = 0))
            }
        } else if (force && cur.src.startsWith("tmdb:")) {
            cur = cur.copy(detailed = false)
        }
        if (cur.src.startsWith("tmdb:tv") && cur.related.isBlank() && cur.detailed) cur = cur.copy(detailed = false)
        if (!cur.detailed) {
            val d = try {
                Api.details(cur, tmdbKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cur
            }
            if (d !== cur) save(d)
            cur = d
        }
        if (cur.src.startsWith("shiki:") && cur.related.isBlank()) {
            val rel = withContext(Dispatchers.IO) { Shiki.relatedFor(cur) }
            cur = cur.copy(related = rel.ifBlank { "none" })
            save(cur)
        }
        if (cur.poster.isBlank() && cur.type in listOf("anime", "manga")) {
            val extra = Api.altPoster(cur)
            if (extra.isNotBlank()) save(cur.copy(poster = extra))
            cur = cur.copy(poster = extra)
        }
        if (cur.poster.isBlank()) {
            val w = if (cur.type !in listOf("other", "book")) null else try {
                Api.wiki(cur.title).firstOrNull { similar(it.title, cur.title) && it.poster.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (w != null) save(cur.copy(poster = w.poster))
            else save(cur.copy(tries = cur.tries + 1))
        }
    }

    private suspend fun translateOverview(id: String) {
        val cur = items.firstOrNull { it.id == id } ?: return
        val o = cur.overview
        if (Lang.en || o.length < 20 || isRu(o)) return
        var ru = ""
        if (aiKey.isNotBlank()) {
            ru = try {
                withContext(Dispatchers.IO) { Ai.translate(o, aiKey, aiModel) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }
        if (ru.isBlank()) {
            ru = try {
                withContext(Dispatchers.IO) { Tr.myMemory(o) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }
        if (ru.isNotBlank()) {
            items.firstOrNull { it.id == id }?.let { update(it.copy(overview = ru)) }
        }
    }

    fun loadDetails(id: String, force: Boolean = false) {
        viewModelScope.launch {
            try {
                enrich(id, force)
                translateOverview(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
            }
        }
    }

    // Догрузка обложек и данных для старых карточек (запускается сама, не чаще раза в минуту)
    fun enrichMissing(reset: Boolean = false) {
        if (enriching) return
        if (reset) {
            tried.clear()
            items.filter { it.tries > 0 }.forEach { update(it.copy(tries = 0)) }
        }
        enriching = true
        viewModelScope.launch {
            try {
                val todo = items.filter {
                    it.status != "inbox" && it.id !in tried && it.tries < 3 &&
                        (it.poster.isBlank() || !it.detailed ||
                            (it.src.startsWith("shiki:") && it.related.isBlank()) ||
                            (it.src.startsWith("tmdb:tv") && it.related.isBlank() && tmdbKey.isNotBlank()) ||
                            (it.type in listOf("anime", "manga") && !isRu(it.title) && !it.src.startsWith("shiki:")))
                }.sortedBy { it.poster.isNotBlank() }.map { it.id } // сначала без обложек, все сразу
                if (todo.isEmpty()) return@launch
                busy += 1
                try {
                    for (id in todo) {
                        tried.add(id)
                        try {
                            enrich(id, false)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                        }
                        delay(300)
                    }
                } finally {
                    busy -= 1
                }
            } finally {
                enriching = false
            }
        }
    }

    suspend fun refreshFeed() {
        PosterFix.retry()
        enrichMissing(true)
        kotlinx.coroutines.withTimeoutOrNull(30000) { while (busy > 0) kotlinx.coroutines.delay(200) }
    }

    // ---------- импорт заметок ----------

    private fun parseLines(text: String, type: String): List<Cand> = text.lines().mapNotNull { raw ->
        var l = raw.replace(lead, "").trim()
        var year: Int? = null
        val m = yearRe.find(l)
        if (m != null) {
            year = m.groupValues[1].toIntOrNull()
            l = l.substring(0, m.range.first).trim()
        }
        l = cleanTitle(l)
        if (l.length < 2) null else Cand(l, type, year)
    }

    fun importText(text: String, type: String, useAi: Boolean) {
        viewModelScope.launch {
            busy += 1
            try {
                var cands: List<Cand>? = null
                if (useAi && aiKey.isNotBlank()) {
                    cands = try {
                        withContext(Dispatchers.IO) { Ai.parseNotes(text, aiKey, aiModel) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.message
                        null
                    }
                }
                val c = addCands(cands ?: parseLines(text, type), "plan")
                message = "Добавлено в каталог: $c"
            } finally {
                busy -= 1
            }
            enrichMissing()
        }
    }

    // ---------- ИИ: галерея и рекомендации ----------

    private fun markScanned(ids: List<String>) {
        val s = HashSet(prefs.getStringSet("scanned", emptySet()) ?: emptySet())
        s.addAll(ids)
        prefs.edit().putStringSet("scanned", s).apply()
    }

    fun resetScanHistory() {
        prefs.edit().remove("scanned").apply()
        message = "История сканирования очищена"
    }

    fun scanGallery() {
        if (aiKey.isBlank()) {
            message = "Добавьте ключ Gemini в настройках (⚙)"
            return
        }
        if (scanning) return
        viewModelScope.launch {
            scanning = true
            scanDone = 0
            scanTotal = 0
            try {
                val skip = HashSet(prefs.getStringSet("scanned", emptySet()) ?: emptySet())
                val shots = withContext(Dispatchers.IO) { Gallery.recent(ctx, scanShots && !useAlbum, skip, scanLimit, if (useAlbum) scanAlbum.trim() else "") }
                if (shots.isEmpty()) {
                    message = if (useAlbum) "В альбоме «$scanAlbum» нет новых изображений" else "Новых изображений для проверки нет"
                    return@launch
                }
                scanTotal = shots.size
                val seen = HashSet<Int>()
                var found = 0
                for (batch in shots.chunked(4)) {
                    val loaded = withContext(Dispatchers.IO) {
                        batch.mapNotNull { (id, uri) ->
                            Gallery.jpeg(ctx, uri, 1024)?.let { Pair(id, it) }
                        }
                    }
                    // одинаковые снимки не отправляем дважды
                    val fresh = loaded.filter { seen.add(it.second.contentHashCode()) }
                    if (fresh.isNotEmpty()) {
                        val cands = withContext(Dispatchers.IO) {
                            Ai.scanImages(fresh.map { it.second }, aiKey, aiModel)
                        }
                        found += addCands(cands, "inbox")
                    }
                    markScanned(batch.map { it.first })
                    scanDone += batch.size
                    delay(3000)
                }
                message = if (found > 0) "Найдено новых тайтлов: $found" else "Ничего нового не найдено"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Ошибка сканирования"
            } finally {
                scanning = false
            }
            enrichMissing()
        }
    }

    fun recommend() {
        if (aiKey.isBlank()) {
            message = "Добавьте ключ Gemini в настройках (⚙)"
            return
        }
        viewModelScope.launch {
            busy += 1
            try {
                val real = items.filter { it.status != "inbox" }
                val liked = real.filter { (it.rating ?: 0.0) >= 7.0 || it.status == "done" || it.fav }
                    .ifEmpty { real }.take(20).map { it.title }
                if (liked.isEmpty()) {
                    message = "Сначала добавьте в каталог несколько тайтлов"
                    return@launch
                }
                val have = real.map { it.title }.take(120)
                val cands = withContext(Dispatchers.IO) { Ai.recommend(liked, have, aiKey, aiModel) }
                val c = addCands(cands, "inbox")
                message = if (c > 0) "Рекомендаций в «Находках»: $c" else "Новых рекомендаций не нашлось"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Ошибка ИИ"
            } finally {
                busy -= 1
            }
            enrichMissing()
        }
    }
}
