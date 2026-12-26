package app.filmcatalog

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Мини-гайд: что это, шаги и пример. Раскрывается по нажатию.
@Composable
fun Guide(what: String, steps: List<String>, example: String) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.primary.copy(alpha = 0.09f))
            .clickable { open = !open }.animateContentSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(if (open) "❔ Как это настроить  ▴" else "❔ Как это настроить  ▾", color = cs.primary, fontWeight = FontWeight.Bold)
        if (open) {
            Text(what)
            steps.forEachIndexed { i, s -> Text("${i + 1}. $s") }
            Text("Пример", fontWeight = FontWeight.Bold)
            Text(example, color = cs.onSurfaceVariant)
        }
    }
}
