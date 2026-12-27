package app.filmcatalog

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

// Все увиденные в расписании серии. Удалить их может только пользователь.
object History {
    private fun key(a: Airing) = a.id + "|" + a.episode

    private fun prefs(c: Context) = c.getSharedPreferences("history", 0)

    private fun removed(c: Context): Set<String> =
        (prefs(c).getString("#removed", "") ?: "").split("\n").filter { it.isNotEmpty() }.toSet()

    @Synchronized
    fun add(c: Context, list: List<Airing>) {
        val gone = removed(c)
        val edit = prefs(c).edit()
        list.filter { key(it) !in gone }.forEach {
            val json = JSONObject().put("id", it.id).put("title", it.title).put("ep", it.episode)
                .put("time", it.time).put("poster", it.poster)
            edit.putString(key(it), json.toString())
        }
        edit.apply()
    }

    // Только то, что уже вышло, новое сверху
    @Synchronized
    fun aired(c: Context): List<Airing> = prefs(c).all.filterKeys { it != "#removed" }.values.mapNotNull {
        try {
            val o = JSONObject(it.toString())
            Airing(o.getString("id"), o.getString("title"), o.getInt("ep"), o.getLong("time"), o.optString("poster"))
        } catch (e: Exception) { null }
    }.filter { it.time <= System.currentTimeMillis() }.sortedByDescending { it.time }

    @Synchronized
    fun remove(c: Context, list: List<Airing>) {
        val gone = removed(c) + list.map { key(it) }
        val edit = prefs(c).edit()
        list.forEach { edit.remove(key(it)) }
        edit.putString("#removed", gone.joinToString("\n")).apply()
    }
}

private fun pastTitle(day: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (day) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        today.minusDays(2) -> "Позавчера"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", Lang.locale))
    }
}

@Composable
fun HistoryList(vm: Vm, fresh: Any?, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var rows by remember(fresh) { mutableStateOf(History.aired(ctx)) }
    var ask by remember { mutableStateOf(false) }
    val zone = java.time.ZoneId.systemDefault()
    if (rows.isEmpty()) Text("История пока пуста. Сюда попадут серии, которые выйдут после этого обновления.")
    rows.groupBy { java.time.Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }.forEach { (day, list) ->
        Text(pastTitle(day), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        list.forEach { a ->
            Row(
                Modifier.fillMaxWidth().panel().clickable { if (vm.items.any { it.id == a.id }) onOpen(a.id) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Img(a.poster, Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text(if (a.episode == 0) "Премьера" else "Серия ${a.episode}", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { History.remove(ctx, listOf(a)); rows = History.aired(ctx) }) { Text("✕") }
            }
        }
    }
    if (rows.isNotEmpty()) TextButton(onClick = { ask = true }) { Text("Очистить историю") }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Очистить историю?") },
        text = { Text("Вышедшие серии будут удалены из этого списка. Вернуть их не получится.") },
        confirmButton = { TextButton(onClick = { History.remove(ctx, rows); rows = emptyList(); ask = false }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Отмена") } }
    )
}
