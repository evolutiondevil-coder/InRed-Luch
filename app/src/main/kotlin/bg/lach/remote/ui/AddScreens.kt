package bg.lach.remote.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.lach.core.*
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Изчислява стойност от базата извън главната нишка. */
@Composable
fun <T> background(vararg keys: Any?, block: suspend () -> T): T? =
    produceState<T?>(null, *keys) { value = withContext(Dispatchers.Default) { block() } }.value

@Composable
fun AddDeviceScreen(vm: MainViewModel) {
    var q by remember { mutableStateOf("") }
    val found = background(q) { if (q.length < 2) null else { delay(150); vm.data.codes.await().search(q) } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Какъв е уредът?", onBack = { vm.back() })
        Field(q, "Търси по марка или модел", Modifier.padding(horizontal = Edge), Icons.Rounded.Search) { q = it }
        if (q.length >= 2) LazyColumn(contentPadding = PaddingValues(Edge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (found != null && found.isEmpty()) item { Text("Няма съвпадение. Избери вида на уреда и пробвай автоматичното търсене.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
            items(found.orEmpty()) { r -> RowItem("${r.brand} ${r.model}".trim(), "${r.category.bg} · ${r.size} бутона", r.category.icon) { vm.open(Screen.Preview(listOf(r))) } }
        } else LazyVerticalGrid(GridCells.Adaptive(96.dp), contentPadding = PaddingValues(Edge, 12.dp, Edge, 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { RowItem("Познай по старото дистанционно", "Натискаш един бутон и уредът се намира сам", Icons.Rounded.SettingsRemote, highlight = true) { vm.open(Screen.Identify(null)) } }
            items(Category.entries) { c ->
                Column(Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button) { vm.open(Screen.Method(c)) }.height(with(LocalDensity.current) { 80.dp + 32.sp.toDp() }).fillMaxWidth().padding(8.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    CategoryBadge(c, 48.dp); Spacer(Modifier.height(8.dp)); WholeText(c.bg, MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun MethodScreen(vm: MainViewModel, category: Category) {
    val ctx = LocalContext.current
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { readText(ctx, it)?.let { t -> vm.importIr(t, fileName(ctx, it), category) } ?: vm.say("Файлът не може да се прочете.") } }
    Column(Modifier.fillMaxSize()) {
        TopBar(category.bg, "Как да го добавим?", { vm.back() })
        LazyColumn(contentPadding = PaddingValues(Edge), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { RowItem("Имам старото дистанционно", "Натискаш един бутон към предавателя и „Лъч“ намира уреда", Icons.Rounded.SettingsRemote, highlight = true) { vm.open(Screen.Identify(category)) } }
            item { RowItem("Знам марката", "Избираш марка и пробваме кодовете ѝ един по един", Icons.Rounded.Sell) { vm.open(Screen.Brands(category, scan = true)) } }
            item { RowItem("Търси автоматично", "За непозната марка. Пробва всички кодове, докато уредът реагира", Icons.Rounded.Radar) { vm.open(if (category == Category.AC) Screen.AcScan(null) else Screen.Scan(category, null)) } }
            item { RowItem("Избери точен модел", "Списък с готови дистанционни", Icons.AutoMirrored.Rounded.FormatListBulleted) { vm.open(Screen.Brands(category, scan = false)) } }
            item { RowItem("Научи бутон по бутон", "Празно дистанционно, в което записваш бутоните сам", Icons.Rounded.School) {
                val d = SavedDevice(name = vm.freeName(category.bg), category = category); vm.saveDevice(d); vm.home(Screen.Edit(d.id)) } }
            item { RowItem("Внеси .ir файл", "От Flipper Zero или друго приложение", Icons.Rounded.FileOpen) { file.launch(arrayOf("*/*")) } }
        }
    }
}

fun readText(ctx: Context, uri: Uri, limit: Int = 4_000_000): String? = runCatching {
    ctx.contentResolver.openInputStream(uri)?.use { s -> val b = s.readNBytesCompat(limit + 1); if (b.size > limit) null else String(b) }
}.getOrNull()

private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16_384)
    while (out.size() < max) { val n = read(buf, 0, minOf(buf.size, max - out.size())); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}

fun fileName(ctx: Context, uri: Uri): String = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: "Дистанционно"

/** Марките, които най-често се срещат в българските домове. */
private val POPULAR = mapOf(
    Category.TV to listOf("Samsung", "LG", "Sony", "Philips", "Panasonic", "TCL", "Hisense", "Toshiba", "Xiaomi", "Sharp", "Grundig", "NEO", "Crown", "Finlux", "Telefunken", "JVC"),
    Category.AC to listOf("Gree", "Daikin", "Midea", "Mitsubishi Electric", "LG", "Samsung", "Panasonic", "Fujitsu", "Toshiba", "Hitachi", "AUX", "Hisense", "TCL", "Haier", "Carrier", "Mitsubishi Heavy"),
    Category.AUDIO to listOf("Sony", "Yamaha", "Samsung", "LG", "Denon", "Pioneer", "Bose", "JBL", "Onkyo", "Philips", "Panasonic", "Logitech", "Edifier"),
    Category.PROJECTOR to listOf("Epson", "BenQ", "Acer", "Optoma", "ViewSonic", "LG", "Sony", "Panasonic", "NEC", "Xiaomi"),
    Category.DISC to listOf("Samsung", "LG", "Sony", "Philips", "Panasonic", "Pioneer", "Toshiba", "Yamaha"),
)

@Composable
fun BrandsScreen(vm: MainViewModel, category: Category, scan: Boolean) {
    var q by remember { mutableStateOf("") }
    val all = background(category) { if (category == Category.AC) vm.data.ac.await().brands() else vm.data.codes.await().brands(category) }
    fun pick(b: String) = vm.open(when { !scan -> Screen.Models(category, b); category == Category.AC -> Screen.AcScan(b); else -> Screen.Scan(category, b) })
    Column(Modifier.fillMaxSize()) {
        TopBar("Избери марка", category.bg, { vm.back() })
        Field(q, "Търси марка", Modifier.padding(horizontal = Edge), Icons.Rounded.Search) { q = it }
        if (all == null) { Waiting("Зареждане на базата…"); return@Column }
        val names = all.map { it.name.lowercase() }.toSet()
        val top = POPULAR[category].orEmpty().filter { it.lowercase() in names }
        val list = all.filter { q.isBlank() || q.lowercase().trim() in it.name.lowercase() }
        LazyColumn(contentPadding = PaddingValues(Edge, 8.dp, Edge, 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (q.isBlank() && top.isNotEmpty()) item {
                FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (b in top) SuggestionChip({ pick(b) }, { Text(b) }, shape = CircleShape) }
            }
            if (list.isEmpty()) item { Text("Тази марка я няма. Пробвай „Търси автоматично“ или научи бутоните от старото дистанционно.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.name }) { b -> RowItem(b.name, if (b.count == 1) "1 вариант" else "${b.count} варианта") { pick(b.name) } }
        }
    }
}

@Composable
fun ModelsScreen(vm: MainViewModel, category: Category, brand: String) {
    var q by remember { mutableStateOf("") }
    val all = background(category, brand) { vm.data.codes.await().remotes(category, brand) }
    val tables = background(category, brand) { if (category == Category.AC) vm.data.ac.await().candidates(brand) else emptyList() }
    fun hit(s: String) = q.isBlank() || q.lowercase().trim() in s.lowercase()
    Column(Modifier.fillMaxSize()) {
        TopBar(brand, category.bg, { vm.back() })
        Field(q, "Търси модел", Modifier.padding(horizontal = Edge), Icons.Rounded.Search) { q = it }
        if (all == null || tables == null) { Waiting("Зареждане на базата…"); return@Column }
        LazyColumn(contentPadding = PaddingValues(Edge, 8.dp, Edge, 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(tables) { i, t -> val name = t.models.take(3).joinToString(", ").ifEmpty { "Вариант ${i + 1}" }
                if (hit(t.models.joinToString(" "))) RowItem(name, "${t.minTemp}–${t.maxTemp}° · " + t.modes.joinToString(", ") { it.bg.lowercase() }) { vm.open(Screen.AcPreview(listOf(t))) } }
            items(all.filter { hit(it.model) }) { r -> RowItem(r.model.ifBlank { "Общ модел" }, "${r.size} бутона") { vm.open(Screen.Preview(listOf(r))) } }
        }
    }
}
