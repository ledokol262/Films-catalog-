@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(vm: Vm, state: LazyListState) {
    var preview by remember { mutableStateOf<Item?>(null) }

    LaunchedEffect(vm.searchQ, vm.searchType) {
        val q = vm.searchQ.trim()
        val key = q + "|" + vm.searchType + "|" + vm.tmdbKey
        // вернулись на вкладку: результаты уже есть, ничего не перезагружаем
        if (key == vm.searchKey && (vm.searchResults.isNotEmpty() || vm.searchErr != null)) return@LaunchedEffect
        delay(if (q.isEmpty()) 0L else 450L)
        vm.searchLoading = true
        vm.searchErr = null
        try {
            val r = if (q.isEmpty()) Api.trending(vm.searchType, vm.tmdbKey)
            else Api.search(q, vm.searchType, vm.tmdbKey)
            vm.searchResults = r
            if (r.isEmpty() && q.isNotEmpty()) vm.searchErr = "Ничего не найдено. Попробуйте другое написание или оригинальное название."
            if (r.isNotEmpty() && q.isNotEmpty()) vm.addHistory(q)
            vm.searchKey = key
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.searchResults = emptyList()
            vm.searchErr = e.message ?: "Ошибка сети"
            vm.searchKey = key
        }
        vm.searchLoading = false
    }

    val q = vm.searchQ
    Column(Modifier.fillMaxSize()) {
        AppBar(title = { Text("Поиск", fontWeight = FontWeight.Bold) })
        OutlinedTextField(
            value = q, onValueChange = { vm.searchQ = it },
            placeholder = { Text("Фильм, аниме, книга…", maxLines = 1) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            trailingIcon = {
                if (q.isNotEmpty()) TextButton(onClick = { vm.searchQ = "" }) { Text("✕") }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )
        Spacer(Modifier.height(6.dp))
        Chips(TYPE_FILTER, vm.searchType) { vm.searchType = it }
        if (q.isBlank() && vm.history.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vm.history.forEach { h ->
                    AssistChip(onClick = { vm.searchQ = h }, label = { Text("🕘 $h") })
                }
                TextButton(onClick = { vm.clearHistory() }) { Text("Очистить") }
            }
        }
        if (vm.searchLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(12.dp, 6.dp))
        if (q.isBlank() && !vm.searchLoading && vm.searchErr == null) {
            Text(
                if (vm.searchResults.isEmpty() && (vm.searchType == "book" || vm.searchType == "other"))
                    "Введите название, чтобы найти данные и обложку"
                else "Популярное на этой неделе",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(12.dp, 8.dp, 12.dp, 0.dp)
            )
        }
        vm.searchErr?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
        LazyColumn(
            state = state,
            flingBehavior = feedFling(),
            contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(vm.searchResults, key = { it.id }) { r ->
                val added = vm.has(r)
                ItemRow(r, onClick = { preview = r }) {
                    Button(onClick = { vm.add(r) }, enabled = !added) { Text(if (added) "✓" else "＋") }
                }
            }
        }
    }

    val p = preview
    if (p != null) PreviewDialog(vm, p) { preview = null }
}
