@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Вибрация напрямую: не зависит от системной настройки «вибрация при касании»
fun vibrate(c: Context, ms: Long = 18) {
    try {
        @Suppress("DEPRECATION")
        val v = c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot((ms * Ui.vibe).toLong().coerceAtLeast(1L), VibrationEffect.DEFAULT_AMPLITUDE))
        else @Suppress("DEPRECATION") v.vibrate(ms)
    } catch (e: Exception) {
    }
}

private fun shikiId(i: Item): Int? {
    val p = i.src.split(":")
    return if (p.size >= 3 && p[0] == "shiki" && p[1] == "anime") p[2].toIntOrNull() else null
}

class Airing(val id: String, val title: String, val episode: Int, val time: Long, val poster: String = "")

// Тайтлы, за выходом которых пользователь решил следить
object Follow {
    var ids by mutableStateOf(setOf<String>())

    fun read(c: Context): Set<String> =
        (c.getSharedPreferences("plan", 0).getString("follow", "") ?: "").split(",").filter { it.isNotEmpty() }.toSet()

    fun toggle(c: Context, id: String) {
        ids = if (id in ids) ids - id else ids + id
        c.getSharedPreferences("plan", 0).edit().putString("follow", ids.joinToString(",")).apply()
        val app = c.applicationContext
        Thread { try { kotlinx.coroutines.runBlocking { loadSchedule(app, Store.load(app)) } } catch (e: Exception) { } }.start()
    }
}

// Выбранные и начатые тайтлы; если ничего не выбрано, всё незавершённое
suspend fun loadSchedule(c: Context, items: List<Item>): List<Airing> = withContext(Dispatchers.IO) {
    val follow = Follow.read(c)
    val mine = items.filter {
        if (follow.isEmpty()) it.status != "done" && it.status != "inbox" else it.id in follow || it.status == "watching"
    }
    val byShiki = mine.mapNotNull { i -> shikiId(i)?.let { it to i } }.toMap()
    val series = byShiki.keys.toList().chunked(50).flatMap { part ->
        try {
            val body = JSONObject().put("query", "{animes(ids:\"${part.joinToString(",")}\",limit:50){id nextEpisodeAt episodesAired}}").toString()
            val a = JSONObject(httpCall("https://shikimori.io/api/graphql", body)).getJSONObject("data").getJSONArray("animes")
            (0 until a.length()).mapNotNull {
                val o = a.getJSONObject(it)
                val item = byShiki[o.getString("id").toInt()]
                val at = try {
                    java.time.OffsetDateTime.parse(o.jstr("nextEpisodeAt")).toInstant().toEpochMilli()
                } catch (e: Exception) { 0L }
                if (at == 0L || item == null) null else Airing(item.id, item.title, o.optInt("episodesAired") + 1, at, item.poster)
            }
        } catch (e: Exception) { emptyList() }
    }
    // премьеры фильмов и сериалов по дате выхода из карточки
    val today = java.time.LocalDate.now()
    val premieres = mine.filter { it.type == "movie" || it.type == "tv" }.mapNotNull { i ->
        val day = try { java.time.LocalDate.parse(i.date) } catch (e: Exception) { null }
        if (day == null || day.isBefore(today)) null
        else Airing(i.id, i.title, 0, day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), i.poster)
    }
    val result = (series + premieres).sortedBy { it.time }
    History.add(c, result)
    // копия для виджета
    val json = JSONArray()
    result.take(20).forEach { json.put(JSONObject().put("title", it.title).put("ep", it.episode).put("time", it.time)) }
    c.getSharedPreferences("plan", 0).edit().putString("cache", json.toString()).apply()
    ScheduleWidget.refresh(c)
    planAlarms(c, result)
    result
}

// Будильник на время выхода каждой выбранной серии
private fun planAlarms(c: Context, list: List<Airing>) {
    if (!c.getSharedPreferences("ui", 0).getBoolean("nEpisodes", false)) return
    val follow = Follow.read(c)
    val alarms = c.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
    list.filter { it.id in follow && it.time > System.currentTimeMillis() }.take(40).forEach { a ->
        val intent = Intent(c, AiringReceiver::class.java)
            .putExtra("id", a.id).putExtra("title", a.title).putExtra("ep", a.episode).putExtra("time", a.time)
        val pending = PendingIntent.getBroadcast(c, a.id.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try { alarms.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, a.time, pending) } catch (e: Exception) { }
    }
}

class AiringReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        // пользователь мог уже отписаться или выключить уведомления
        if (id !in Follow.read(context) || !context.getSharedPreferences("ui", 0).getBoolean("nEpisodes", false)) return
        val time = intent.getLongExtra("time", 0L)
        Lang.load(context)
        val date = java.text.SimpleDateFormat(tr("d MMMM 'в' HH:mm"), Lang.locale).format(java.util.Date(time))
        val episode = intent.getIntExtra("ep", 0)
        val text = if (episode > 0) "Серия $episode выходит сегодня, $date" else "Премьера сегодня, $date"
        Lang.load(context)
        notifyNews(context, id.hashCode(), intent.getStringExtra("title") ?: "Новая серия", text)
    }
}

fun notifyNews(c: Context, id: Int, title: String, text: String) {
    val m = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) m.createNotificationChannel(NotificationChannel("news", "Новинки", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    @Suppress("DEPRECATION")
    val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, "news") else android.app.Notification.Builder(c)
    try {
        m.notify(
            id, b.setSmallIcon(R.drawable.ic_set_play).setContentTitle(tr(title)).setContentText(tr(text))
                .setStyle(android.app.Notification.BigTextStyle().bigText(tr(text))).setContentIntent(open).setAutoCancel(true).build()
        )
    } catch (e: Exception) {
    }
}

private fun dayTitle(day: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (day) {
        today -> "Сегодня"
        today.plusDays(1) -> "Завтра"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Lang.locale))
            .replaceFirstChar { it.uppercase() }
    }
}

@Composable
fun PlanScreen(vm: Vm, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Airing>?>(null) }
    var picked by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Follow.ids) { list = loadSchedule(ctx, vm.items.toList()) }
    val zone = java.time.ZoneId.systemDefault()
    fun dayOf(a: Airing) = java.time.Instant.ofEpochMilli(a.time).atZone(zone).toLocalDate()
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Расписание", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        PageTabs(listOf("Впереди", "Вышло"), page) { page = it }
        if (page == 1) HistoryList(vm, list, onOpen)
        else {
        val all = list
        // неделя: точки показывают, сколько выходит в этот день
        Row(Modifier.fillMaxWidth().panel().padding(6.dp)) {
            (0L..6L).forEach { n ->
                val day = java.time.LocalDate.now().plusDays(n)
                val count = all?.count { dayOf(it) == day } ?: 0
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (picked == day) cs.primary.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { picked = if (picked == day) null else day }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(day.format(java.time.format.DateTimeFormatter.ofPattern("EE", Lang.locale)), style = MaterialTheme.typography.labelSmall)
                    Text(day.dayOfMonth.toString(), fontWeight = FontWeight.Bold)
                    Text(if (count == 0) " " else "•".repeat(count.coerceAtMost(3)), color = cs.primary)
                }
            }
        }
        if (all == null) CircularProgressIndicator()
        else {
            val shown = all.filter { picked == null || dayOf(it) == picked }
            if (shown.isEmpty()) Text("Здесь пусто. Отметьте в карточке «Следить за выходом».")
            shown.groupBy { dayOf(it) }.forEach { (day, items) ->
                Text(dayTitle(day), color = cs.primary, fontWeight = FontWeight.Bold)
                items.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().panel().clickable { onOpen(a.id) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Img(a.poster, Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            Text(
                                if (a.episode == 0) "Премьера"
                                else "Серия ${a.episode} · " + java.text.SimpleDateFormat("HH:mm", Lang.locale).format(java.util.Date(a.time)),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(110.dp))
    }
}

class ScheduleWidget : android.appwidget.AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: android.appwidget.AppWidgetManager, ids: IntArray) {
        Lang.load(context)
        val max = context.getSharedPreferences("ui", 0).getInt("widgetN", 5)
        val a = try {
            JSONArray(context.getSharedPreferences("plan", 0).getString("cache", "[]"))
        } catch (e: Exception) { JSONArray() }
        val lines = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.getLong("time") > System.currentTimeMillis() - 86400000L }.take(max).map {
                val day = java.text.SimpleDateFormat("EE d.MM", Lang.locale).format(java.util.Date(it.getLong("time")))
                val name = it.getString("title").let { t -> if (t.length > 24) t.take(23) + "…" else t }
                day + "  " + name + if (it.getInt("ep") > 0) " · " + it.getInt("ep") else ""
            }
        val views = android.widget.RemoteViews(context.packageName, R.layout.widget_schedule)
        views.setTextViewText(R.id.widget_title, tr("Расписание выхода"))
        views.setTextViewText(R.id.widget_list, if (lines.isEmpty()) tr("Откройте вкладку «Расписание»") else lines.joinToString("\n"))
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        )
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(c: Context) {
            try {
                val m = android.appwidget.AppWidgetManager.getInstance(c)
                val ids = m.getAppWidgetIds(ComponentName(c, ScheduleWidget::class.java))
                if (ids.isNotEmpty()) ScheduleWidget().onUpdate(c, m, ids)
            } catch (e: Exception) {
            }
        }
    }
}

// Сессии пересмотра: сколько раз пересмотрено и на какой серии сейчас
object Sessions {
    var data by mutableStateOf(mapOf<String, Pair<Int, Int>>())
    private var prefs: android.content.SharedPreferences? = null

    fun load(c: Context) {
        val p = c.getSharedPreferences("rewatch", 0)
        prefs = p
        data = p.all.mapNotNull { (key, value) ->
            val parts = value.toString().split(",")
            if (parts.size == 2) key to ((parts[0].toIntOrNull() ?: 0) to (parts[1].toIntOrNull() ?: 0)) else null
        }.toMap()
        Follow.ids = Follow.read(c)
    }

    fun set(id: String, count: Int, current: Int) {
        data = data + (id to (count to current))
        prefs?.edit()?.putString(id, "$count,$current")?.apply()
    }

    // Серия, на которой остановились при повторном просмотре
    fun observe(id: String, last: Int, total: Int) {
        val (count, current) = data[id] ?: (0 to 0)
        if (last in 1 until total) set(id, count, last)
        else if (last >= total && current > 0) set(id, count + 1, 0)
    }
}

@Composable
fun SessionBlock(item: Item) {
    if (!Ui.sessions || item.status != "done" || (item.type != "anime" && item.type != "tv")) return
    val (count, current) = Sessions.data[item.id] ?: (0 to 0)
    val total = item.episodes ?: item.progress
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Пересмотрено раз: $count", Modifier.weight(1f))
            TextButton(enabled = count > 0, onClick = { Sessions.set(item.id, count - 1, current) }) { Text("−") }
            TextButton(onClick = { Sessions.set(item.id, count + 1, current) }) { Text("+") }
        }
        if (current == 0) OutlinedButton(onClick = { Sessions.set(item.id, count, 1) }) { Text("Начать пересмотр") }
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Пересматриваю: серия $current", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { Sessions.set(item.id, count, current - 1) }) { Text("−") }
            TextButton(onClick = {
                if (total > 0 && current + 1 > total) Sessions.set(item.id, count + 1, 0) else Sessions.set(item.id, count, current + 1)
            }) { Text("+") }
        }
    }
}

@Composable
fun FollowButton(item: Item) {
    if ((!Ui.schedule && !Ui.nEpisodes) || (item.type != "anime" && item.type != "tv" && item.type != "movie")) return
    val ctx = LocalContext.current
    SoftChip(if (item.id in Follow.ids) "🔔 Слежу за выходом" else "🔕 Следить за выходом", item.id in Follow.ids, { Follow.toggle(ctx, item.id) })
    if (item.id in Follow.ids && !Ui.nEpisodes) Text("Чтобы получать уведомления, включите их в настройках", style = MaterialTheme.typography.bodySmall)
}

// Фоновая проверка раз в 12 часов: новые серии и продолжения
class CheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Lang.load(applicationContext)
        Thread {
            try { check(applicationContext) } catch (e: Exception) { }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    private fun check(c: Context) {
        val ui = c.getSharedPreferences("ui", 0)
        val seen = c.getSharedPreferences("seen", 0)
        val every = Store.load(c)
        if (ui.getBoolean("schedule", false) || ui.getBoolean("nEpisodes", false)) kotlinx.coroutines.runBlocking { loadSchedule(c, every) }
        val mangaDay = ui.getInt("mangaDay", 0)
        val calendar = java.util.Calendar.getInstance()
        val stamp = "" + calendar.get(java.util.Calendar.YEAR) + "-" + calendar.get(java.util.Calendar.DAY_OF_YEAR)
        if (mangaDay == calendar.get(java.util.Calendar.DAY_OF_WEEK) && seen.getString("manga", "") != stamp) {
            val reading = every.filter { it.type == "manga" && it.status == "watching" }
            if (reading.isNotEmpty()) {
                notifyNews(c, 9001, "Проверьте новые главы", reading.take(4).joinToString(", ") { it.title })
                seen.edit().putString("manga", stamp).apply()
            }
        }
        val items = every.filter { it.type == "anime" }
        if (ui.getBoolean("nSeasons", false)) {
            val have = items.mapNotNull { shikiId(it) }.toSet()
            val follow = Follow.read(c)
            for (i in items.filter { it.id in follow }.take(60)) {
                val id = shikiId(i) ?: continue
                val a = JSONArray(httpCall("https://shikimori.io/api/animes/$id/related", attempts = 1))
                for (n in 0 until a.length()) {
                    val r = a.getJSONObject(n)
                    val next = r.optJSONObject("anime") ?: continue
                    val sid = next.optInt("id")
                    if (r.optString("relation") !in listOf("Sequel", "Продолжение") || sid in have) continue
                    // сообщаем о том, что анонсировано или уже выходит
                    if (next.optString("status") !in listOf("anons", "ongoing") || seen.getBoolean("s$sid", false)) continue
                    notifyNews(c, sid, next.optString("russian").ifBlank { next.optString("name") }, "Новый сезон к «" + i.title + "»" + next.optString("aired_on").let { d -> if (d.length == 10) ", выход $d" else "" })
                    seen.edit().putBoolean("s$sid", true).apply()
                }
                Thread.sleep(400)
            }
        }
    }

    companion object {
        fun schedule(c: Context) {
            try {
                val s = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
                val p = c.getSharedPreferences("ui", 0)
                if (!p.getBoolean("nEpisodes", false) && !p.getBoolean("nSeasons", false) &&
                    !p.getBoolean("schedule", false) && p.getInt("mangaDay", 0) == 0
                ) { s.cancel(7); return }
                if (s.getPendingJob(7) != null) return
                s.schedule(
                    JobInfo.Builder(7, ComponentName(c, CheckJob::class.java))
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(12L * 60 * 60 * 1000).setPersisted(true).build()
                )
            } catch (e: Exception) {
            }
        }
    }
}
