@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Окно предпросмотра тайтла из поиска или новинок
@Composable
fun PreviewDialog(vm: Vm, p0: Item, onClose: () -> Unit) {
    var p by remember(p0.id) { mutableStateOf(p0) }
    // у результатов поиска нет описания и жанров: подгружаем, пока открыто окно
    LaunchedEffect(p0.id) {
        if (!p0.detailed) {
            try {
                p = Api.details(p0, vm.tmdbKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
            }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(p.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.poster.isNotBlank()) {
                    Img(p.poster, Modifier.fillMaxWidth().height(240.dp).panel(RoundedCornerShape(14.dp)), ContentScale.Fit, hi = true)
                }
                if (p.alt.isNotBlank()) Text(p.alt, style = MaterialTheme.typography.labelMedium)
                Text(
                    listOfNotNull(
                        typeLabel(p.type), p.year?.toString(), p.country.ifBlank { null },
                        p.score?.let { "★ %.1f".format(it) }
                    ).joinToString(" · "),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge
                )
                if (p.genres.isNotBlank()) Text(p.genres, style = MaterialTheme.typography.bodySmall)
                if (p.overview.isNotBlank()) Text(p.overview.take(600), style = MaterialTheme.typography.bodySmall)
                Text("Добавить как:", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    STATUS_PICK.forEach { (k, l) ->
                        OutlinedButton(
                            onClick = {
                                if (vm.add(p.copy(status = k))) {
                                    vm.message = "Добавлено: " + p.title
                                    vm.enrichMissing()
                                } else vm.message = "Уже есть в каталоге"
                                onClose()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) { Text(l, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } }
    )
}
