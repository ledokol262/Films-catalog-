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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Отправка прогресса в ваш список на Shikimori
object ShikiSync {
    private const val BASE = "https://shikimori.io"
    private const val REDIRECT = "urn:ietf:wg:oauth:2.0:oob"
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    var status by mutableStateOf("Не подключено")
    var connected by mutableStateOf(false)

    fun load(c: Context) {
        prefs = c.getSharedPreferences("shiki", 0)
        connected = get("refresh").isNotEmpty()
        if (connected) status = "Подключено: " + get("nick")
    }

    fun get(key: String) = prefs?.getString(key, "") ?: ""
    private fun put(vararg pairs: Pair<String, String>) {
        prefs?.edit()?.apply { pairs.forEach { putString(it.first, it.second) } }?.apply()
    }

    fun authUrl(app: String, id: String, secret: String): String {
        put("app" to app.trim(), "id" to id.trim(), "secret" to secret.trim())
        return "$BASE/oauth/authorize?client_id=" + enc(id.trim()) + "&redirect_uri=" + enc(REDIRECT) +
            "&response_type=code&scope=user_rates"
    }

    fun connect(code: String) {
        status = "Подключаю…"
        scope.launch {
            status = try {
                token("authorization_code", "code=" + enc(code.trim()) + "&redirect_uri=" + enc(REDIRECT))
                val me = JSONObject(call("GET", "/api/users/whoami"))
                put("user" to me.getInt("id").toString(), "nick" to me.optString("nickname"))
                connected = true
                "Подключено: " + me.optString("nickname")
            } catch (e: Exception) {
                "Не получилось: " + e.message
            }
        }
    }

    fun disconnect() {
        put("access" to "", "refresh" to "", "user" to "", "nick" to "")
        connected = false
        status = "Не подключено"
    }

    // Ждём несколько секунд, чтобы быстрые нажатия «+1» ушли одним запросом
    fun changed(item: Item) {
        val p = item.src.split(":")
        if (!connected || p.size < 3 || p[0] != "shiki") return
        val target = p[2].toIntOrNull() ?: return
        val manga = p[1] == "manga"
        jobs.remove(item.id)?.cancel()
        jobs[item.id] = scope.launch {
            delay(3000)
            status = try {
                send(item, target, manga)
                "Отправлено: " + item.title
            } catch (e: Exception) {
                "Ошибка отправки: " + e.message
            }
        }
    }

    private fun send(item: Item, target: Int, manga: Boolean) {
        val type = if (manga) "Manga" else "Anime"
        val user = get("user").toInt()
        val rate = JSONObject()
            .put("status", when (item.status) { "done" -> "completed"; "watching" -> "watching"; else -> "planned" })
            .put(if (manga) "chapters" else "episodes", item.progress)
        item.rating?.let { rate.put("score", it.toInt()) }
        val found = JSONArray(authed("GET", "/api/v2/user_rates?user_id=$user&target_id=$target&target_type=$type"))
        if (found.length() > 0) {
            authed("PUT", "/api/v2/user_rates/" + found.getJSONObject(0).getInt("id"), JSONObject().put("user_rate", rate).toString())
        } else {
            rate.put("user_id", user).put("target_id", target).put("target_type", type)
            authed("POST", "/api/v2/user_rates", JSONObject().put("user_rate", rate).toString())
        }
    }

    private fun authed(method: String, path: String, body: String? = null): String = try {
        call(method, path, body)
    } catch (e: Exception) {
        if (e.message != "401") throw e
        token("refresh_token", "refresh_token=" + enc(get("refresh")))
        call(method, path, body)
    }

    private fun token(grant: String, extra: String) {
        val form = "grant_type=$grant&client_id=" + enc(get("id")) + "&client_secret=" + enc(get("secret")) + "&" + extra
        val o = JSONObject(call("POST", "/oauth/token", form, "application/x-www-form-urlencoded", false))
        put("access" to o.getString("access_token"), "refresh" to o.getString("refresh_token"))
    }

    private fun call(
        method: String, path: String, body: String? = null,
        contentType: String = "application/json", auth: Boolean = true
    ): String {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.requestMethod = method
        c.setRequestProperty("User-Agent", get("app").ifBlank { "FilmCatalog" })
        if (auth) c.setRequestProperty("Authorization", "Bearer " + get("access"))
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", contentType)
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        if (code !in 200..299) throw Exception(code.toString())
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
