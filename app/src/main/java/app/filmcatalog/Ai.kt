package app.filmcatalog

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

// title — что искать, ru — русское название, orig — оригинальное
data class Cand(val title: String, val type: String, val year: Int?, val ru: String = "", val orig: String = "")

object Ai {
    private fun call(key: String, model: String, parts: JSONArray): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${enc(model.trim())}:generateContent?key=${enc(key.trim())}"
        if (Lang.en) parts.put(tp("Answer in English: put English titles in the \"ru\" field and write all text in English."))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2)
            )
        var resp: String? = null
        var failure: Exception? = null
        for (n in 1..3) {
            try {
                resp = httpCall(url, body.toString(), 60000, 1)
                break
            } catch (e: HttpEx) {
                failure = Exception(
                    when (e.code) {
                        429 -> "Лимит ИИ исчерпан, попробуйте позже"
                        503 -> "Серверы ИИ перегружены, попробуйте позже"
                        400, 401, 403, 404 -> "ИИ недоступен: проверьте ключ и название модели в настройках (${e.code})"
                        else -> "Ошибка ИИ: ${e.code}"
                    }
                )
                if (e.code != 429 && e.code != 503 && e.code < 500) break
                if (n < 3) Thread.sleep(6000L * n)
            } catch (e: Exception) {
                failure = Exception("Нет связи с ИИ")
                if (n < 3) Thread.sleep(2000L * n)
            }
        }
        if (resp == null) throw (failure ?: Exception("Ошибка ИИ"))
        val cands = JSONObject(resp).optJSONArray("candidates") ?: return "[]"
        val content = cands.optJSONObject(0)?.optJSONObject("content") ?: return "[]"
        val ps = content.optJSONArray("parts") ?: return "[]"
        return (0 until ps.length()).joinToString("") { ps.optJSONObject(it)?.optString("text") ?: "" }
    }

    private fun strip(t: String) = t.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

    private fun parse(t: String): List<Cand> {
        val s = strip(t)
        val arr = try {
            JSONArray(s)
        } catch (e: Exception) {
            try {
                val o = JSONObject(s)
                o.optJSONArray("items") ?: o.optJSONArray("titles") ?: JSONArray()
            } catch (e2: Exception) {
                JSONArray()
            }
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val ru = o.jstr("ru").trim()
            val orig = o.jstr("orig").trim().ifBlank { o.jstr("title").trim() }
            val title = ru.ifBlank { orig }
            if (title.length < 2) null else Cand(
                title,
                when (o.jstr("type")) {
                    "anime" -> "anime"
                    "tv" -> "tv"
                    "manga" -> "manga"
                    "book" -> "book"
                    else -> "movie"
                },
                o.jint("year"),
                ru,
                orig
            )
        }
    }

    private fun tp(t: String) = JSONObject().put("text", t)

    private const val FORMAT =
        "Верни ТОЛЬКО JSON-массив объектов вида {\"ru\": \"название на русском (как в русском прокате или на Shikimori)\", " +
            "\"orig\": \"оригинальное или английское название\", \"type\": \"movie|tv|anime|manga|book\", \"year\": число или null}. " +
            "Поле ru заполни, если знаешь устоявшееся русское название, иначе оставь пустым. " +
            "Манхва, маньхуа и вебтуны всегда имеют тип manga. " +
            "Правила: народные сокращения и транслитерацию раскрывай (ре зеро = Re:Zero, САО = Sword Art Online). " +
            "Без номера сезона бери первый сезон основного сериала, а не спецвыпуск, фильм или спин-офф. " +
            "Убирай из названий эмодзи, номера списка и пометки. Если не уверен в year или orig, ставь null или пустую строку, не угадывай."

    // Несколько изображений за один запрос: меньше обращений к ИИ
    fun scanImages(jpegs: List<ByteArray>, key: String, model: String): List<Cand> {
        val prompt = "Ты помогаешь вести каталог фильмов, сериалов, аниме, манги и книг. На изображениях (скриншоты или " +
            "фото) найди названия таких произведений: постеры, обложки, подписи, списки, рекомендации, обсуждения. " +
            "Игнорируй интерфейс, рекламу и общие слова. " + FORMAT +
            " Ничего не выдумывай и не повторяй одно произведение дважды. Если названий нет, верни []."
        val parts = JSONArray().put(tp(prompt))
        for (b in jpegs) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(b, Base64.NO_WRAP))
                )
            )
        }
        return parse(call(key, model, parts))
    }

    fun parseNotes(notes: String, key: String, model: String): List<Cand> {
        val prompt = "Ниже заметки пользователя со списком фильмов, сериалов, аниме, манги и книг (возможно с мусором, " +
            "номерами, комментариями). Выдели только названия. " + FORMAT + " Определи тип по названию. Заметки:\n" + notes
        return parse(call(key, model, JSONArray().put(tp(prompt))))
    }

    // Что имел в виду пользователь, если обычный поиск ничего не нашёл
    fun identify(title: String, type: String, key: String, model: String): Cand? =
        parse(call(key, model, JSONArray().put(tp(
            "Определи одно произведение по названию, которое записал пользователь: «$title» (тип: $type). " +
                "Оно может быть с опечаткой, сокращением или неточным переводом. Если не узнаёшь, верни []. " + FORMAT
        )))).firstOrNull()

    fun recommend(liked: List<String>, have: List<String>, key: String, model: String): List<Cand> {
        val prompt = "Пользователь любит: " + liked.joinToString("; ") + ". Уже есть в его каталоге: " +
            have.joinToString("; ") + ". Предложи 8 других подходящих тайтлов (фильмы, сериалы, аниме, манга, книги), " +
            "которых нет в каталоге, с разнообразием. " + FORMAT + " Только существующие произведения."
        return parse(call(key, model, JSONArray().put(tp(prompt))))
    }

    // Подборка озвучек по общему мнению зрителей (оценка ИИ, а не данные сайтов)
    fun dub(item: Item, pref: String, key: String, model: String): String {
        val prompt = "Тайтл: «" + item.title + "»" + (if (item.alt.isNotBlank()) " (оригинал: " + item.alt + ")" else "") +
            (item.year?.let { ", $it год" } ?: "") + ", тип: " + typeLabel(item.type) + ". " +
            "Какие русские озвучки или дубляжи существуют для него и какая чаще всего считается лучшей по мнению зрителей? " +
            (if (pref.isNotBlank()) "Предпочтения пользователя: $pref. " else "") +
            "Не выдумывай студии, если не уверен, так и скажи. " +
            "Верни JSON-объект {\"best\": \"название озвучки\", \"why\": \"1-2 предложения почему\", " +
            "\"others\": [\"студия — короткая заметка\"]}."
        val raw = call(key, model, JSONArray().put(tp(prompt)))
        return try {
            val o = JSONObject(strip(raw))
            val best = o.jstr("best").trim()
            if (best.isBlank()) "" else {
                val oa = o.optJSONArray("others")
                val others = if (oa == null) "" else (0 until oa.length()).joinToString("\n") { "• " + oa.optString(it) }
                "⭐ Лучший вариант: $best\n" + o.jstr("why").trim() +
                    (if (others.isNotBlank()) "\n\nДругие варианты:\n$others" else "") +
                    "\n\nПодборка ИИ по общему мнению зрителей, возможны неточности."
            }
        } catch (e: Exception) {
            ""
        }
    }

    fun translate(text: String, key: String, model: String): String {
        val prompt = "Переведи на русский язык аннотацию к произведению. Сохрани смысл и стиль, без пояснений. " +
            "Верни JSON-объект {\"text\": \"перевод\"}. Текст:\n" + text.take(3000)
        val raw = call(key, model, JSONArray().put(tp(prompt)))
        return try {
            JSONObject(strip(raw)).jstr("text").trim()
        } catch (e: Exception) {
            ""
        }
    }
}
