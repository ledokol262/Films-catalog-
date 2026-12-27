package app.filmcatalog

import android.content.Context
import android.content.res.Resources
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import java.util.Locale

// Русский, если так настроен телефон, иначе английский; можно выбрать вручную
object Lang {
    var en = false
    var choice = "auto"

    fun load(c: Context) {
        choice = c.getSharedPreferences("lang", 0).getString("choice", "auto") ?: "auto"
        val system = Resources.getSystem().configuration.locales[0].language
        en = choice == "en" || (choice == "auto" && system != "ru")
    }

    fun set(c: Context, value: String) {
        c.getSharedPreferences("lang", 0).edit().putString("choice", value).apply()
        load(c)
    }

    val locale: Locale get() = Locale(if (en) "en" else "ru")
    val tmdb: String get() = if (en) "en-US" else "ru-RU"
    val wiki: String get() = if (en) "en" else "ru"
    val shiki: String get() = if (en) "name" else "russian"
}

private val cyrillic = Regex("[А-Яа-яЁё]")

// Строки с подстановками: {} превращается в группу
private val patterns: List<Pair<Regex, String>> by lazy {
    val list = ArrayList<Pair<String, String>>()
    EN.forEach { (key, value) ->
        val k = key.replace(Regex("%\\.?\\d*[fd]%?"), "{}")
        val v = value.replace(Regex("%\\.?\\d*[fd]%?"), "{}")
        when {
            k == "{} {} из {}" -> {}
            k.contains("{}") && k != "{q}" -> list.add(k to v)
            k.endsWith(" ") || k.endsWith(":") || k.endsWith("«") -> list.add("$k{}" to "$v{}")
            k.startsWith(" ") || k.startsWith(",") -> list.add("{}$k" to "{}$v")
        }
    }
    list.add("{} ▾" to "{} ▾")
    list.sortedByDescending { it.first.replace("{}", "").length }.map { (k, v) ->
        Regex("^" + k.split("{}").joinToString("(.*?)") { Regex.escape(it) } + "$", RegexOption.DOT_MATCHES_ALL) to v
    }
}

private val numbered = Regex("^(\\d+)\\. (.+)$", RegexOption.DOT_MATCHES_ALL)
private val counted = Regex("^(\\S+) (\\d+) из (\\d+)$")

fun tr(s: String): String {
    if (!Lang.en || !cyrillic.containsMatchIn(s)) return s
    EN[s]?.let { return it }
    numbered.find(s)?.let { m -> return m.groupValues[1] + ". " + tr(m.groupValues[2]) }
    val items = s.split(", ")
    if (items.size > 1 && items.all { it in EN }) return items.joinToString(", ") { EN.getValue(it) }
    if (s.length > 300) return s
    counted.find(s)?.let { m -> return tr(m.groupValues[1]) + " " + m.groupValues[2] + " of " + m.groupValues[3] }
    if (s.contains(" · ")) return s.split(" · ").joinToString(" · ") { tr(it) }
    for ((regex, value) in patterns) {
        val m = regex.find(s) ?: continue
        val parts = value.split("{}")
        return buildString {
            parts.forEachIndexed { i, part ->
                append(part)
                if (i < parts.size - 1) append(tr(m.groupValues.getOrElse(i + 1) { "" }))
            }
        }
    }
    return s
}

// Все обычные надписи приложения проходят через перевод
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = LocalTextStyle.current
) {
    androidx.compose.material3.Text(
        text = tr(text), modifier = modifier, color = color, fontSize = fontSize, fontStyle = fontStyle,
        fontWeight = fontWeight, fontFamily = fontFamily, letterSpacing = letterSpacing,
        textDecoration = textDecoration, textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
        softWrap = softWrap, maxLines = maxLines, minLines = minLines, style = style
    )
}
