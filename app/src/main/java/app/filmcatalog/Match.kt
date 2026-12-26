package app.filmcatalog

// Похожесть строк по парам букв: прощает опечатки (0..1)
fun dice(a: String, b: String): Double {
    if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
    val left = a.windowed(2).toMutableList()
    val total = left.size + b.length - 1
    var hit = 0
    b.windowed(2).forEach { if (left.remove(it)) hit++ }
    return 2.0 * hit / total
}

// Поиск по каталогу: ё=е, любой порядок слов, небольшие опечатки
fun matches(i: Item, needle: String): Boolean {
    val text = i.title + " " + i.alt
    val flat = normTitle(text)
    val words = text.split(" ").map { normTitle(it) }
    return needle.split(" ").map { normTitle(it) }.filter { it.isNotEmpty() }
        .all { q -> flat.contains(q) || (q.length > 3 && words.any { dice(q, it) >= 0.6 }) }
}
