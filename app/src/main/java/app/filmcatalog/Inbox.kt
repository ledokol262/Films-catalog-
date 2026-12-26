@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun InboxScreen(vm: Vm, act: Actions, state: LazyListState, onOpen: (String) -> Unit) {
    val inbox by remember {
        derivedStateOf { vm.items.filter { it.status == "inbox" }.sortedByDescending { it.added } }
    }
    Column(Modifier.fillMaxSize()) {
        AppBar(
            title = { Text("Находки", fontWeight = FontWeight.Bold) },
            actions = {
                if (inbox.size > 1) TextButton(onClick = { vm.acceptAll() }) { Text("Добавить все") }
            }
        )
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = panelColor()),
            border = glassBorder()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ИИ находит тайтлы на ваших скриншотах и подбирает рекомендации.", style = MaterialTheme.typography.bodySmall)
                Chips(
                    listOf("shots" to "Скриншоты", "all" to "Вся галерея", "album" to "Альбом"),
                    if (vm.useAlbum) "album" else if (vm.scanShots) "shots" else "all",
                    pad = 0.dp
                ) {
                    vm.useAlbum = it == "album"
                    if (it != "album") vm.scanShots = it == "shots"
                    vm.savePrefs()
                }
                if (vm.useAlbum) {
                    val actx = androidx.compose.ui.platform.LocalContext.current
                    var albums by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(listOf<String>()) }
                    androidx.compose.runtime.LaunchedEffect(vm.scanning) {
                        albums = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Gallery.albums(actx) }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        vm.scanAlbum, { vm.scanAlbum = it; vm.savePrefs() }, singleLine = true,
                        label = { Text("Название альбома") }, modifier = Modifier.fillMaxWidth()
                    )
                    if (albums.isNotEmpty()) Chips(albums.map { it to it }, vm.scanAlbum, pad = 0.dp) { vm.scanAlbum = it; vm.savePrefs() }
                    Guide(
                        "Приложение проверит картинки только из одной папки галереи.",
                        listOf("Откройте галерею и посмотрите, как называется альбом.", "Впишите название так же или выберите кнопку ниже поля.", "Нажмите «Сканировать» и разрешите доступ к фото."),
                        "Вы складываете постеры в альбом «Посмотреть». Впишите: Посмотреть"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = act.scan, enabled = !vm.scanning) {
                        Text(if (vm.scanning) "Сканирую…" else "🔍 Сканировать")
                    }
                    OutlinedButton(onClick = { vm.recommend() }, enabled = vm.busy == 0) { Text("✨ Рекомендации") }
                }
                if (vm.scanning) {
                    LinearProgressIndicator(
                        progress = { if (vm.scanTotal > 0) vm.scanDone.toFloat() / vm.scanTotal else 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Обработано ${vm.scanDone} из ${vm.scanTotal}", style = MaterialTheme.typography.labelMedium)
                } else if (vm.busy > 0) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (vm.aiKey.isBlank()) {
                    Text(
                        "Добавьте бесплатный ключ Gemini в настройках (⚙ на вкладке «Каталог»).",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        if (inbox.isEmpty()) {
            Text(
                "Здесь появятся найденные тайтлы. Подтвердите нужные одним нажатием.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(inbox, key = { it.id }) { r ->
                ItemRow(r, onClick = { onOpen(r.id) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Button(
                            onClick = { vm.accept(r.id) },
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) { Text("＋") }
                        TextButton(onClick = { vm.remove(r.id) }) { Text("✕") }
                    }
                }
            }
        }
    }
}
