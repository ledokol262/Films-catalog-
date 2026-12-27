@file:OptIn(ExperimentalMaterial3Api::class)

package app.filmcatalog

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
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
private fun Hint(t: String) = Text(
    t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
)

private class SettingsSection(val id: String, val title: String, val hint: String, val icon: Int)

private val SECTIONS = listOf(
    SettingsSection("look", "Оформление", "Стиль, тема, цвета, обои", R.drawable.ic_set_look),
    SettingsSection("feed", "Лента", "Фильтры, прокрутка, «Продолжить»", R.drawable.ic_set_feed),
    SettingsSection("bar", "Нижняя панель", "Вкладки, подписи, вибрация", R.drawable.ic_set_bar),
    SettingsSection("card", "Карточка", "Блоки и полоска действий", R.drawable.ic_set_card),
    SettingsSection("watch", "Просмотр и сайты", "Браузер, озвучки, где смотреть", R.drawable.ic_set_play),
    SettingsSection("data", "Поиск и ИИ", "TMDB, Gemini, сканирование", R.drawable.ic_set_spark),
    SettingsSection("news", "Расписание и уведомления", "Новые серии и сезоны", R.drawable.ic_set_spark),
    SettingsSection("acc", "Аккаунты и импорт", "Shikimori, YummyAnime", R.drawable.ic_set_user),
    SettingsSection("store", "Данные и копии", "Резервная копия, дубликаты", R.drawable.ic_set_save)
)

@Composable
private fun SectionRow(s: SettingsSection, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(LocalDesign.current.radius)
    Row(
        Modifier.fillMaxWidth().appear(SECTIONS.indexOf(s) * 35).clip(shape).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).background(cs.primary.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            Ic(s.icon, tint = cs.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.titleMedium)
            Text(s.hint, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun Toggle2(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        androidx.compose.material3.Switch(on, set)
    }
}

@Composable
fun SettingsScreen(vm: Vm, act: Actions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var addingSite by remember { mutableStateOf(false) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = page.isNotEmpty()) { page = "" }
    Column(Modifier.fillMaxSize()) {
        AppBar(
            title = { Text(SECTIONS.firstOrNull { it.id == page }?.title ?: "Настройки", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = { if (page.isEmpty()) onBack() else page = "" }) { Ic(R.drawable.ic_back) } }
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (page.isEmpty()) listOf(
                "Внешний вид" to listOf("look", "feed", "bar", "card"),
                "Просмотр и новости" to listOf("watch", "news", "acc"),
                "Данные" to listOf("data", "store")
            ).forEach { (header, ids) ->
                Text(header, Modifier.padding(start = 8.dp, top = 10.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Column(Modifier.fillMaxWidth().panel().padding(4.dp)) {
                    ids.forEach { id -> SECTIONS.first { it.id == id }.let { sec -> SectionRow(sec) { page = sec.id } } }
                }
            }
            if (page.isEmpty()) {
                val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }
                Column(
                    Modifier.fillMaxWidth().panel().clickable {
                        openUrl(ctx, vm.browserPkg, "https://github.com/ledokol262/Films-catalog-/releases")
                    }.padding(16.dp)
                ) {
                    Text("Обновления на GitHub  ›", style = MaterialTheme.typography.titleMedium)
                    Text("Установлена версия $version. Свежий файл лежит в Releases.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (page == "news") Group("Расписание и уведомления") {
                Guide(
                    "Уведомления приходят только о тайтлах, которые вы выбрали сами.",
                    listOf("Включите «Уведомлять о новых сериях» и разрешите уведомления.", "Откройте карточку аниме и нажмите «Следить за выходом».", "В день выхода придёт сообщение с номером серии, датой и временем."),
                    "Выбраны два тайтла: уведомления будут только о них. Время указано по выходу в Японии, озвучка появляется позже."
                )
                val ask = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { ok -> if (!ok) vm.message = "Без разрешения уведомления не придут" }
                fun apply() {
                    Ui.save(); CheckJob.schedule(ctx)
                    if (android.os.Build.VERSION.SDK_INT >= 33 && (Ui.nEpisodes || Ui.nSeasons || Ui.mangaDay > 0)) ask.launch("android.permission.POST_NOTIFICATIONS")
                }
                Toggle2("Вкладка «Расписание»", Ui.schedule) { Ui.schedule = it; Ui.save(); CheckJob.schedule(ctx) }
                Text("Строк в виджете расписания: ${Ui.widgetN}")
                androidx.compose.material3.Slider(
                    Ui.widgetN.toFloat(), { Ui.widgetN = it.toInt() }, valueRange = 3f..8f, steps = 4,
                    onValueChangeFinished = { Ui.save(); ScheduleWidget.refresh(ctx) }
                )
                Text("Напоминать проверить главы манги")
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Нет", 2 to "Пн", 3 to "Вт", 4 to "Ср", 5 to "Чт", 6 to "Пт", 7 to "Сб", 1 to "Вс").forEach { (day, label) ->
                        SoftChip(label, Ui.mangaDay == day, { Ui.mangaDay = day; apply() })
                    }
                }
                Toggle2("Уведомлять о новых сериях", Ui.nEpisodes) { Ui.nEpisodes = it; apply() }
                Toggle2("Уведомлять о новых сезонах", Ui.nSeasons) { Ui.nSeasons = it; apply() }
                Hint("Проверка идёт в фоне примерно раз в 12 часов. Для аниме, найденных через Shikimori.")
            }
            if (page == "look") Group("Оформление") {
                Text("Тема")
                Chips(listOf("dark" to "Тёмная", "system" to "Системная", "light" to "Светлая"), vm.theme, pad = 0.dp) {
                    vm.theme = it
                    vm.savePrefs()
                }
                Text("Цвет акцента")
                Chips(
                    listOf("violet" to "Фиолетовый", "blue" to "Синий", "teal" to "Бирюзовый", "pink" to "Розовый", "orange" to "Оранжевый", "green" to "Зелёный", "red" to "Красный", "gold" to "Золотой", "cyan" to "Голубой", "indigo" to "Индиго", "rose" to "Малиновый", "lime" to "Лайм", "coffee" to "Кофейный", "graphite" to "Графит"),
                    vm.accent, pad = 0.dp
                ) {
                    vm.accent = it
                    vm.savePrefs()
                }
                Text("Вид списка")
                Chips(
                    listOf("grid" to "Крупная сетка", "grid_s" to "Мелкая сетка", "list" to "Список", "compact" to "Компактно"),
                    vm.viewMode, pad = 0.dp
                ) {
                    vm.viewMode = it
                    vm.savePrefs()
                }
            }

            if (page == "look") Group("Интерфейс") {
                Text("Стиль оформления")
                Chips(
                    listOf("glass" to "Стекло (Apple)", "oneui" to "Баланс (One UI)", "material" to "Material (Google)"),
                    vm.design, pad = 0.dp
                ) {
                    vm.design = it
                    vm.savePrefs()
                }
                if (vm.design == "glass") {
                    Text("Сила стекла")
                    Chips(listOf("1" to "Слабая", "2" to "Средняя", "3" to "Сильная"), vm.glass.coerceIn(1, 3).toString(), pad = 0.dp) {
                        vm.glass = it.toInt()
                        vm.savePrefs()
                    }
                }
                if (vm.design == "material") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = vm.dynamicColors, onCheckedChange = { vm.dynamicColors = it; vm.savePrefs() })
                        Spacer(Modifier.width(10.dp))
                        Text("Цвета из обоев (Material You, Android 12+)")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = vm.haptics, onCheckedChange = { vm.haptics = it; vm.savePrefs() })
                    Spacer(Modifier.width(10.dp))
                    Text("Тактильный отклик")
                }
                Text("Размер карточек в сетке")
                Chips(listOf("112" to "Мелкие", "140" to "Средние", "176" to "Крупные"), vm.cardSize.toString(), pad = 0.dp) {
                    vm.cardSize = it.toInt()
                    vm.savePrefs()
                }
                Text("Стартовая вкладка")
                Chips(listOf("catalog" to "Каталог", "search" to "Поиск", "inbox" to "Находки"), vm.startTab, pad = 0.dp) {
                    vm.startTab = it
                    vm.savePrefs()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = vm.showBadges, onCheckedChange = { vm.showBadges = it; vm.savePrefs() })
                    Spacer(Modifier.width(10.dp))
                    Text("Оценки на постерах")
                }
            }

            if (page == "look") Group("Язык / Language") {
                Chips(listOf("auto" to "Auto", "ru" to "Русский", "en" to "English"), Lang.choice, pad = 0.dp) {
                    Lang.set(ctx, it)
                    vm.reloadSites()
                    (ctx as? android.app.Activity)?.recreate()
                }
            }
            if (page == "look") UiSettings(vm, "Вид")
            if (page == "feed") UiSettings(vm, "Лента")
            if (page == "bar") UiSettings(vm, "Панель")
            if (page == "card") UiSettings(vm, "Карточка")
            if (page == "acc") {
                UiSettings(vm, "Импорт")
                Group("Shikimori: отправлять прогресс") {
                Guide(
                    "Ваши серии и оценки будут попадать в список на Shikimori.",
                    listOf("Откройте shikimori.io/oauth/applications и создайте приложение.", "В поле Redirect URI впишите urn:ietf:wg:oauth:2.0:oob и отметьте user_rates.", "Перенесите название, ID и секрет в поля ниже, получите код и вставьте его."),
                    "Название приложения: MoyKatalog. Секрет никому не отправляйте."
                )
                    var app by remember { mutableStateOf(ShikiSync.get("app")) }
                    var cid by remember { mutableStateOf(ShikiSync.get("id")) }
                    var secret by remember { mutableStateOf(ShikiSync.get("secret")) }
                    var code by remember { mutableStateOf("") }
                    Text(ShikiSync.status)
                    if (ShikiSync.connected) OutlinedButton(onClick = { ShikiSync.disconnect() }) { Text("Отключить") }
                    else {
                        Hint("1. Откройте shikimori.io/oauth/applications и создайте приложение. Redirect URI: urn:ietf:wg:oauth:2.0:oob, права: user_rates. 2. Впишите сюда название, ID и секрет. 3. Нажмите «Получить код», разрешите доступ и вставьте код.")
                        androidx.compose.material3.OutlinedTextField(app, { app = it }, label = { Text("Название приложения") }, singleLine = true)
                        androidx.compose.material3.OutlinedTextField(cid, { cid = it }, label = { Text("Client ID") }, singleLine = true)
                        androidx.compose.material3.OutlinedTextField(
                            secret, { secret = it }, label = { Text("Client Secret") }, singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                        OutlinedButton(enabled = app.isNotBlank() && cid.isNotBlank() && secret.isNotBlank(), onClick = {
                            openUrl(ctx, vm.browserPkg, ShikiSync.authUrl(app, cid, secret))
                        }) { Text("Получить код") }
                        androidx.compose.material3.OutlinedTextField(code, { code = it }, label = { Text("Код") }, singleLine = true)
                        androidx.compose.material3.Button(enabled = code.isNotBlank(), onClick = { ShikiSync.connect(code) }) { Text("Подключить") }
                    }
                }
                Group("YummyAnime: статусы и оценки") {
                Guide(
                    "Приложение забирает ваши списки и досмотренные серии и отправляет статус и оценку.",
                    listOf("Введите те же ник и пароль, что на сайте.", "Нажмите «Войти», затем «Загрузить сейчас».", "Смотрите на сайте под своим аккаунтом, тогда серии засчитаются."),
                    "Досмотрели третью серию на сайте: после загрузки в карточке будет «Серия 3»."
                )
                    var user by remember { mutableStateOf("") }
                    var pass by remember { mutableStateOf("") }
                    var token by remember { mutableStateOf(YummySync.get("app")) }
                    Text(YummySync.status)
                    if (YummySync.connected) {
                        val pullScope = androidx.compose.runtime.rememberCoroutineScope()
                        Toggle2("Забирать серии при запуске", Ui.autoPull) { Ui.autoPull = it; Ui.save() }
                        Toggle2("Добавлять новые тайтлы из списка", Ui.addRemote) { Ui.addRemote = it; Ui.save() }
                        androidx.compose.material3.Button(onClick = { pullScope.launch { YummySync.pull(vm, true) } }) { Text("Загрузить сейчас") }
                        if (YummySync.pulled.isNotBlank()) Text(YummySync.pulled)
                        OutlinedButton(onClick = { YummySync.disconnect() }) { Text("Выйти") }
                    }
                    else {
                        Hint("Вход как на сайте. Пароль не сохраняется, остаётся только ключ входа. Токен приложения необязателен.")
                        androidx.compose.material3.OutlinedTextField(user, { user = it }, label = { Text("Ник или почта") }, singleLine = true)
                        androidx.compose.material3.OutlinedTextField(
                            pass, { pass = it }, label = { Text("Пароль") }, singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                        )
                        androidx.compose.material3.OutlinedTextField(token, { token = it }, label = { Text("Токен приложения (необязательно)") }, singleLine = true)
                        androidx.compose.material3.Button(
                            enabled = user.isNotBlank() && pass.isNotBlank(),
                            onClick = { YummySync.login(user, pass, token); pass = "" }
                        ) { Text("Войти") }
                    }
                }
                Group("AniList: импорт списка") {
                Guide(
                    "Разовый перенос открытого списка по нику, пароль не нужен.",
                    listOf("Откройте свой профиль на anilist.co.", "Убедитесь, что список открыт для всех.", "Впишите ник и нажмите «Аниме» или «Манга»."),
                    "Адрес anilist.co/user/Ivan — значит, ник Ivan."
                )
                    var nick by remember { mutableStateOf("") }
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    androidx.compose.material3.OutlinedTextField(nick, { nick = it }, label = { Text("Ник на AniList") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("anime" to "Аниме", "manga" to "Манга").forEach { (type, label) ->
                            OutlinedButton(enabled = nick.isNotBlank(), onClick = {
                                scope.launch {
                                    val list = aniList(nick, type)
                                    if (list.isEmpty()) vm.message = "Список не найден, пуст или закрыт"
                                    else {
                                        val added = list.count { vm.add(it) }
                                        vm.message = "Добавлено: $added из ${list.size}"
                                        vm.enrichMissing()
                                    }
                                }
                            }) { Text(label) }
                        }
                    }
                }
            }
            if (page == "watch") Group("Открывать по умолчанию") {
                listOf("movie" to "Фильмы", "tv" to "Сериалы", "anime" to "Аниме", "manga" to "Манга", "book" to "Книги").forEach { (type, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        DropChip(
                            Ui.defaults[type].orEmpty().ifBlank { "Первый в списке" },
                            listOf("" to "Первый в списке") + vm.sites.filter { siteMatches(it, type) }.map { it.name to it.name }
                        ) { Ui.defaults = Ui.defaults + (type to it); Ui.save() }
                    }
                }
            }
            if (page == "watch") Group("Просмотр и ссылки") {
                Text("Браузер для ссылок")
                Chips(
                    listOf("brave" to "Brave", "chrome" to "Chrome", "firefox" to "Firefox", "edge" to "Edge", "yandex" to "Яндекс", "system" to "Системный"),
                    vm.browser, pad = 0.dp
                ) {
                    vm.browser = it
                    vm.savePrefs()
                }
                Hint("Если выбранного браузера нет на телефоне, ссылка откроется в системном.")
                OutlinedTextField(
                    value = vm.dubPref, onValueChange = { vm.dubPref = it; vm.savePrefs() },
                    label = { Text("Любимые озвучки (для подборки), например: AniLibria, Dream Cast") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (page == "data") Group("Источники данных") {
                Guide(
                    "TMDB даёт постеры и описания фильмов и сериалов. Без ключа часть данных будет беднее.",
                    listOf("Зарегистрируйтесь на themoviedb.org.", "Откройте Настройки, затем API, и получите ключ.", "Вставьте ключ в поле ниже."),
                    "Подойдёт строка из поля API Key (v3)."
                )
                Hint(
                    "Аниме и манга ищутся на Shikimori (русские названия и описания), книги в Google Книгах, " +
                        "остальное в русской Википедии. Для фильмов и сериалов нужен бесплатный ключ TMDB: " +
                        "themoviedb.org → Settings → API → «API Key» (v3 auth)."
                )
                OutlinedTextField(
                    value = vm.tmdbKey, onValueChange = { vm.tmdbKey = it.trim(); vm.savePrefs() },
                    label = { Text("TMDB API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }

            if (page == "data") Group("ИИ Gemini") {
                Guide(
                    "Ключ нужен, чтобы приложение распознавало названия на картинках и в заметках.",
                    listOf("Откройте aistudio.google.com/apikey и войдите в аккаунт Google.", "Нажмите Create API key и скопируйте длинную строку.", "Вставьте её в поле ключа ниже."),
                    "Ключ обычно начинается с букв AIza. Никому его не показывайте."
                )
                Hint(
                    "Бесплатный ключ: aistudio.google.com → Get API key. Нужен для сканирования скриншотов, " +
                        "рекомендаций и перевода. На бесплатном тарифе Google может использовать отправленные данные " +
                        "для улучшения своих продуктов, поэтому по умолчанию проверяются только скриншоты."
                )
                OutlinedTextField(
                    value = vm.aiKey, onValueChange = { vm.aiKey = it.trim(); vm.savePrefs() },
                    label = { Text("Gemini API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vm.aiModel, onValueChange = { vm.aiModel = it.trim(); vm.savePrefs() },
                    label = { Text("Модель Gemini") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Сколько снимков проверять за раз")
                Chips(listOf("20" to "20", "40" to "40", "80" to "80"), vm.scanLimit.toString(), pad = 0.dp) {
                    vm.scanLimit = it.toInt()
                    vm.savePrefs()
                }
                OutlinedButton(onClick = { vm.resetScanHistory() }) { Text("Сбросить историю сканирования") }
            }

            if (page == "watch") Group("Сайты «Где смотреть / читать»") {
                Guide(
                    "Можно добавить любой свой сайт. Вместо названия тайтла в адресе пишется {q}.",
                    listOf("Найдите что-нибудь на сайте через его поиск.", "Скопируйте адрес страницы с результатами.", "Замените в нём искомое слово на {q} и добавьте сайт."),
                    "https://example.com/search?text=матрица превращается в https://example.com/search?text={q}"
                )
                Hint(
                    "Первый сайт в списке считается основным: на нём строится большая кнопка в карточке. " +
                        "Добавьте любой сайт, и приложение будет само искать на нём каждый тайтл."
                )
                vm.sites.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((if (i == 0) "★ " else "") + s.name, fontWeight = FontWeight.Medium)
                            Text(
                                siteHost(s.url) + " · " + when (s.kind) {
                                    "anime" -> "аниме"
                                    "film" -> "фильмы и сериалы"
                                    "video" -> "всё видео"
                                    "read" -> "читать"
                                    else -> "везде"
                                },
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (s.url.contains("google.com/search") && s.url.contains("site:")) {
                            TextButton(onClick = { vm.redetectSite(i) }) { Text("↻") }
                        }
                        if (i > 0) TextButton(onClick = { vm.siteToTop(i) }) { Text("★") }
                        TextButton(onClick = { vm.removeSite(i) }) { Text("✕") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { addingSite = true }) { Text("＋ Добавить сайт") }
                    TextButton(onClick = { vm.resetSites() }) { Text("Стандартные") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Открывать в приложениях, если установлены", Modifier.weight(1f))
                    androidx.compose.material3.Switch(Ui.useApps, { Ui.useApps = it; Ui.save() })
                }
                Text("Добавить одним нажатием")
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (Lang.en) intlSites() else listOf(
                        Site("YouTube", "https://www.youtube.com/results?search_query={q}", "video"),
                        Site("VK Видео", "https://vkvideo.ru/?q={q}", "video"),
                        Site("Rutube", "https://rutube.ru/search/?query={q}", "video"),
                        Site("Кинопоиск", "https://www.kinopoisk.ru/index.php?kp_query={q}", "film"),
                        Site("Okko", "https://okko.tv/search/{q}", "film"),
                        Site("Иви", "https://www.ivi.ru/search/?q={q}", "film"),
                        Site("ЛитРес", "https://www.litres.ru/search/?q={q}", "read")
                    )).filter { preset -> vm.sites.none { it.name == preset.name } }.forEach { preset ->
                        SoftChip("＋ " + preset.name, false, { vm.addSite(preset) })
                    }
                }
            }

            if (page == "store") Group("Экспорт по категориям") {
                Guide(
                    "Можно сохранить не весь каталог, а только нужные разделы.",
                    listOf("Отметьте категории.", "«Сохранить файл» создаст копию для восстановления.", "«Отправить текстом» — простой список для друзей."),
                    "Отметьте только «Аниме» и сохраните файл: в нём будет лишь аниме."
                )
                var picked by remember { mutableStateOf(setOf("anime")) }
                val chosen = vm.items.filter { it.type in picked }
                val save = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) try {
                        ctx.contentResolver.openOutputStream(uri)?.use { it.write(Store.toJson(vm.items.filter { x -> x.type in picked }).toByteArray()) }
                        vm.message = "Файл сохранён"
                    } catch (e: Exception) { vm.message = "Не удалось сохранить" }
                }
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TYPE_FILTER.filter { it.first != "all" }.forEach { (type, label) ->
                        SoftChip(label, type in picked, { picked = if (type in picked) picked - type else picked + type })
                    }
                }
                Text("Выбрано записей: ${chosen.size}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = chosen.isNotEmpty(), onClick = { save.launch("catalog-" + picked.joinToString("-") + ".json") }) { Text("Сохранить файл") }
                    OutlinedButton(enabled = chosen.isNotEmpty(), onClick = { shareList(ctx, "Мой список", chosen) }) { Text("Отправить текстом") }
                }
            }
            if (page == "store") Group("Данные") {
                OutlinedButton(onClick = {
                    vm.enrichMissing(reset = true)
                    vm.message = "Догружаю обложки и данные…"
                }) { Text("Догрузить обложки и данные") }
                OutlinedButton(onClick = { vm.mergeDuplicates() }) { Text("Найти и объединить дубликаты") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        shareList(ctx, "Хочу посмотреть", vm.items.filter { it.status == "plan" })
                    }) { Text("Поделиться «Хочу»") }
                    OutlinedButton(onClick = {
                        shareList(ctx, "Завершено", vm.items.filter { it.status == "done" })
                    }) { Text("«Завершено»") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = act.exportBackup) { Text("Сохранить копию") }
                    OutlinedButton(onClick = act.importBackup) { Text("Загрузить копию") }
                }
            }
        }
    }
    if (addingSite) SiteDialog(vm) { addingSite = false }
}

@Composable
fun SiteDialog(vm: Vm, onClose: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var word by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("video") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Новый сайт") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Hint(
                    "Вставьте адрес сайта: приложение само попробует найти его строку поиска. Можно ввести только " +
                        "название сайта (поиск пойдёт через Google). Если авто-поиск не нашёлся, найдите на сайте " +
                        "любое слово, скопируйте адрес страницы с результатами и впишите это слово ниже. " +
                        "В адресе можно писать {q} (русское название) и {o} (оригинальное)."
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Адрес или название сайта") }, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = word, onValueChange = { word = it },
                    label = { Text("Слово, которое вы искали (необязательно)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Название (необязательно)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Chips(
                    listOf("anime" to "Аниме", "film" to "Фильмы", "video" to "Всё видео", "read" to "Читать", "all" to "Везде"),
                    kind, pad = 0.dp
                ) { kind = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (url.isNotBlank()) {
                    vm.addSiteAuto(name, url, word, kind)
                }
                onClose()
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }
    )
}

@Composable
fun AddDialog(vm: Vm) {
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("movie") }
    var year by remember { mutableStateOf("") }
    var poster by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    val close = { vm.showAdd = false }
    AlertDialog(
        onDismissRequest = { close() },
        title = { Text("Своя карточка") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Chips(TYPE_PICK, type, pad = 0.dp) { type = it }
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Название") }, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = year, onValueChange = { year = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Год (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = poster, onValueChange = { poster = it },
                    label = { Text("Ссылка на картинку (иначе найду сам)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = link, onValueChange = { link = it },
                    label = { Text("Ссылка на сайт (необязательно)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Hint("Обложка, описание и русское название подберутся автоматически.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.addCustom(title, type, year.toIntOrNull(), poster, link)
                close()
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = { close() }) { Text("Отмена") } }
    )
}

@Composable
fun ImportDialog(vm: Vm, act: Actions, initial: String) {
    var text by remember(initial) { mutableStateOf(initial) }
    var type by remember { mutableStateOf("movie") }
    var useAi by remember { mutableStateOf(vm.aiKey.isNotBlank()) }
    AlertDialog(
        onDismissRequest = { vm.incoming = null },
        title = { Text("Импорт списка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("По одному названию на строку. Русские названия, обложки и данные подтянутся автоматически, повторы пропускаются.")
                Chips(TYPE_PICK, type, pad = 0.dp) { type = it }
                if (vm.aiKey.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useAi, onCheckedChange = { useAi = it })
                        Text("Разобрать с ИИ (сам определит названия и типы)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    minLines = 5, maxLines = 9, modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = act.pickTxt) { Text("📄 Из файла .txt") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.importText(text, type, useAi)
                vm.incoming = null
            }) { Text("Импортировать") }
        },
        dismissButton = { TextButton(onClick = { vm.incoming = null }) { Text("Отмена") } }
    )
}
