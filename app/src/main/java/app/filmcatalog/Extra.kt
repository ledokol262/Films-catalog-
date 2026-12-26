package app.filmcatalog

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Переключатель разделов со скользящей плашкой
@Composable
fun PageTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val style = LocalDesign.current.id
    val material = style == "material"
    val base = if (material) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().panel(CircleShape).padding(4.dp)
    BoxWithConstraints(base) {
        val w = maxWidth / titles.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.75f, stiffness = 420f), label = "tabs")
        // Material: черта под вкладкой; остальные стили: скользящая плашка
        if (material) Box(Modifier.align(Alignment.BottomStart).offset(x = x + 24.dp).width(w - 48.dp).height(3.dp).background(cs.primary, CircleShape))
        else Box(Modifier.offset(x = x).width(w).height(40.dp).background(if (style == "oneui") cs.onSurface else cs.primary, CircleShape))
        Row {
            titles.forEachIndexed { i, t ->
                Box(Modifier.width(w).height(40.dp).clip(CircleShape).clickable { onSelect(i) }, contentAlignment = Alignment.Center) {
                    val color = if (i != selected) cs.onSurface else when (style) {
                        "material" -> cs.primary
                        "oneui" -> cs.surface
                        else -> cs.onPrimary
                    }
                    Text(t, color = color, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

// Дневник просмотров: что и когда отмечали
object Diary {
    var entries by mutableStateOf(listOf<String>())

    fun add(text: String) {
        val day = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        entries = (listOf("$day · $text") + entries).take(100)
        Ui.save()
    }
}

// Любое касание списка закрывает открытую панель
fun Modifier.tapToClose(active: Boolean, close: () -> Unit): Modifier =
    if (!active) this else pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
            close()
        }
    }

// Прозрачная кнопка добавления с размытием под ней
@Composable
fun GlassAdd(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(62.dp).liquidGlass(AppBackdrop, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("＋", color = cs.primary, style = MaterialTheme.typography.headlineMedium) }
}
