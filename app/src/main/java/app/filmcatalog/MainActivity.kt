package app.filmcatalog

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

class Actions(
    val pickTxt: () -> Unit,
    val scan: () -> Unit,
    val exportBackup: () -> Unit,
    val importBackup: () -> Unit
)

class MainActivity : ComponentActivity() {
    private val vm: Vm by viewModels()

    private val pickTxt = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                vm.incoming = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) {
            }
        }
    }

    private val exportL = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray()) }
                vm.message = "Копия сохранена"
            } catch (e: Exception) {
                vm.message = "Не удалось сохранить копию"
            }
        }
    }

    private val importL = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val s = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (s != null) vm.importJson(s)
            } catch (e: Exception) {
                vm.message = "Не удалось открыть файл"
            }
        }
    }

    private val permL = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.scanGallery() else vm.message = "Для сканирования нужен доступ к фото"
    }

    private fun scan() {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) vm.scanGallery() else permL.launch(p)
    }

    private val actions by lazy {
        Actions(
            pickTxt = { pickTxt.launch("text/*") },
            scan = { scan() },
            exportBackup = { exportL.launch("catalog-backup.json") },
            importBackup = { importL.launch("*/*") }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        Ui.load(this)
        // обложки хранятся на телефоне и не скачиваются заново при прокрутке
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.3).build() }
                .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(400L * 1024 * 1024).build() }
                .respectCacheHeaders(false)
                .build()
        )
        setContent {
            AppTheme(vm.theme, vm.accent, vm.design, vm.glass, vm.dynamicColors) { Root(vm, actions) }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onReturn()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            i.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.handleShared(it) }
        }
    }
}

private val DarkC = darkColorScheme(
    primary = Color(0xFFB4A7FF), onPrimary = Color(0xFF1E1650),
    primaryContainer = Color(0xFF3A2F8F), onPrimaryContainer = Color(0xFFE6E0FF),
    secondary = Color(0xFF5DD6C0), onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF2C3A4A), onSecondaryContainer = Color(0xFFD7E3F8),
    background = Color(0xFF0F0F14), onBackground = Color(0xFFE8E6F0),
    surface = Color(0xFF17171E), onSurface = Color(0xFFE8E6F0),
    surfaceVariant = Color(0xFF25252F), onSurfaceVariant = Color(0xFFA9A7B8),
    outline = Color(0xFF454556), error = Color(0xFFFF8A80)
)

private val LightC = lightColorScheme(
    primary = Color(0xFF5B4BD6), onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E0FF), onPrimaryContainer = Color(0xFF1E1650),
    secondary = Color(0xFF00796B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE7F5), onSecondaryContainer = Color(0xFF1B2733),
    background = Color(0xFFF7F6FB), onBackground = Color(0xFF1C1B22),
    surface = Color.White, onSurface = Color(0xFF1C1B22),
    surfaceVariant = Color(0xFFE9E7F2), onSurfaceVariant = Color(0xFF5E5C6E),
    outline = Color(0xFFB8B6C6), error = Color(0xFFB3261E)
)

private fun accentColor(name: String, dark: Boolean): Color = when (name) {
    "red" -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
    "cyan" -> if (dark) Color(0xFF5CE1FF) else Color(0xFF00788C)
    "indigo" -> if (dark) Color(0xFF9FA8FF) else Color(0xFF3949AB)
    "rose" -> if (dark) Color(0xFFFFA6C1) else Color(0xFFAD1457)
    "lime" -> if (dark) Color(0xFFCDEB6A) else Color(0xFF5A6E00)
    "coffee" -> if (dark) Color(0xFFD7B49E) else Color(0xFF6D4C41)
    "graphite" -> if (dark) Color(0xFFD0D4DC) else Color(0xFF37474F)
    "gold" -> if (dark) Color(0xFFFFD866) else Color(0xFF8D6E00)
    "teal" -> if (dark) Color(0xFF5DD6C0) else Color(0xFF00796B)
    "pink" -> if (dark) Color(0xFFFF9EC4) else Color(0xFFC2185B)
    "orange" -> if (dark) Color(0xFFFFB86B) else Color(0xFFE65100)
    "green" -> if (dark) Color(0xFF8EDC8E) else Color(0xFF2E7D32)
    "blue" -> if (dark) Color(0xFF6AB0FF) else Color(0xFF1E6FE0)
    else -> if (dark) Color(0xFFB4A7FF) else Color(0xFF5B4BD6)
}

@Composable
fun AppTheme(
    mode: String, accent: String, design: String, glass: Int, dynamic: Boolean,
    content: @Composable () -> Unit
) {
    val dark = when (mode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val ctx = LocalContext.current
    val acc = if (design == "oneui" && accent == "violet") "blue" else accent
    var base = if (dark) DarkC else LightC
    if (design == "oneui") {
        base = base.copy(
            background = if (dark) Color(0xFF000000) else Color(0xFFF2F3F7),
            surface = if (dark) Color(0xFF1C1C20) else Color.White,
            surfaceVariant = if (dark) Color(0xFF2B2B30) else Color(0xFFE7E9EF)
        )
    }
    val p = accentColor(acc, dark)
    val onC = if (dark) Color.White else Color(0xFF1B1B1B)
    var scheme = base.copy(
        primary = p,
        onPrimary = if (dark) Color(0xFF14121F) else Color.White,
        secondary = p,
        primaryContainer = lerp(base.surface, p, 0.30f),
        onPrimaryContainer = onC,
        secondaryContainer = lerp(base.surface, p, 0.28f),
        onSecondaryContainer = onC
    )
    // палитра Material: весь фон в оттенке выбранного цвета
    if (design == "material") scheme = scheme.copy(
        background = lerp(scheme.background, p, 0.07f), surface = lerp(scheme.surface, p, 0.11f),
        surfaceVariant = lerp(scheme.surfaceVariant, p, 0.18f)
    )
    // One UI: спокойный нейтральный фон и отдельные карточки
    if (design == "oneui") scheme = scheme.copy(
        background = if (dark) Color(0xFF000000) else Color(0xFFF2F2F5),
        surface = if (dark) Color(0xFF17171A) else Color(0xFFFFFFFF),
        surfaceVariant = if (dark) Color(0xFF232327) else Color(0xFFE8E8ED)
    )
    if (Ui.amoled && dark) scheme = scheme.copy(background = Color(0xFF000000), surface = Color(0xFF101012))
    if (design == "material" && dynamic && Build.VERSION.SDK_INT >= 31) {
        scheme = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    }
    val spec = when (design) {
        "oneui" -> Design("oneui", 28.dp, 0, true, 0.82f, 320f)
        "material" -> Design("material", if (Ui.round) 26.dp else 14.dp, 0, false, 0.7f, 450f)
        else -> Design("glass", 24.dp, glass.coerceIn(1, 3), false, 0.82f, 300f)
    }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalDesign provides spec, LocalGlass provides spec.glass,
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * Ui.font),
            content = content
        )
    }
}
