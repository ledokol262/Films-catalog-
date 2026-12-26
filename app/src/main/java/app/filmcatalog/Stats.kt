@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

@Composable
private fun Bar(label: String, value: Int, max: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, modifier = Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(
            progress = { if (max > 0) value.toFloat() / max else 0f },
            modifier = Modifier.weight(1f).height(8.dp)
        )
        Text(value.toString(), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = panelColor()), border = glassBorder()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
fun StatsScreen(vm: Vm, onBack: () -> Unit) {
    val real = vm.items.filter { it.status != "inbox" }
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val doneYear = real.count {
        it.status == "done" && it.doneAt > 0 &&
            Calendar.getInstance().apply { timeInMillis = it.doneAt }.get(Calendar.YEAR) == year
    }
    val rated = real.mapNotNull { it.rating }
    val avg = if (rated.isEmpty()) null else rated.average()
    val byType = TYPE_PICK.map { (k, l) -> l to real.count { it.type == k } }.filter { it.second > 0 }
    val byStatus = STATUS_PICK.map { (k, l) -> l to real.count { it.status == k } }
    val genres = real.flatMap { it.genres.split(", ") }.filter { it.isNotBlank() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6)
    val countries = real.map { it.country }.filter { it.isNotBlank() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5)

    Column(Modifier.fillMaxSize()) {
        AppBar(
            title = { Text("Статистика", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = onBack) { Ic(R.drawable.ic_back) } }
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (Diary.entries.isNotEmpty()) {
                Text("Дневник просмотров", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                Diary.entries.take(15).forEach { Text(it) }
            }
            Section("Итого") {
                Text("Всего в каталоге: ${real.size}")
                Text("Завершено в $year году: $doneYear")
                Text("Средняя моя оценка: " + (avg?.let { "%.1f".format(it) } ?: "пока нет оценок"))
                Text("Отмечено серий, глав и страниц: ${real.sumOf { it.progress }}")
                Text("Избранное: ${real.count { it.fav }}")
            }
            if (byType.isNotEmpty()) {
                Section("По категориям") {
                    val m = byType.maxOf { it.second }
                    byType.forEach { (l, c) -> Bar(l, c, m) }
                }
            }
            Section("По статусам") {
                val m = byStatus.maxOf { it.second }
                byStatus.forEach { (l, c) -> Bar(l, c, m) }
            }
            if (genres.isNotEmpty()) {
                Section("Любимые жанры") {
                    val m = genres.first().value
                    genres.forEach { Bar(it.key, it.value, m) }
                }
            }
            if (countries.isNotEmpty()) {
                Section("Страны") {
                    val m = countries.first().value
                    countries.forEach { Bar(it.key, it.value, m) }
                }
            }
        }
    }
}
