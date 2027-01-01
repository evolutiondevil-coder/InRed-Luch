package bg.lach.remote.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import bg.lach.core.*
import bg.lach.remote.BlasterState
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen
import bg.lach.remote.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Confirm(title: String, text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(onDismiss,
    confirmButton = { TextButton({ onDismiss(); onYes() }) { Text(yes, color = LocalLook.current.danger) } }, dismissButton = { TextButton(onDismiss) { Text("Отказ") } }, title = { Text(title) }, text = { Text(text) })

@Composable
fun EditScreen(vm: MainViewModel, id: String) {
    val lib by vm.library.collectAsState(); val d = lib.device(id)
    if (d == null) { LaunchedEffect(Unit) { vm.home() }; return }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(d.name) }
    var editing by remember { mutableStateOf<SavedButton?>(null) }; var learning by remember { mutableStateOf<Teach?>(null) }; var deleting by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(IrFile.write(d).toByteArray()) } }.isSuccess }; vm.say(if (ok) "Файлът е записан." else "Файлът не се записа.") } }
    fun change(f: (SavedDevice) -> SavedDevice) = vm.update { l -> l.device(id)?.let { l.put(f(it)) } ?: l }
    Column(Modifier.fillMaxSize()) {
        TopBar("Промени уреда", d.name, { vm.back() }) { IconButton({ change { it.copy(pinned = !it.pinned) } }) { Icon(if (d.pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (d.pinned) "Махни от любими" else "Добави в любими", tint = if (d.pinned) MaterialTheme.colorScheme.primary else LocalContentColor.current) } }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Edge, 4.dp, Edge, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { NameAndRoom(name, d.room, lib.rooms, { name = it; if (it.isNotBlank()) change { x -> x.copy(name = it.trim()) } }, { r -> change { it.copy(room = r) } }) }
            if (d.acTable == null) {
                item { Section(if (d.buttons.isEmpty()) "Бутони" else "Бутони (${d.buttons.size})") }
                if (d.buttons.isEmpty()) item { Text("Още няма бутони. Натисни „Научи бутон“ и използвай старото дистанционно.", Modifier.padding(4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(d.buttons, key = { it.id }) { b -> RowItem(b.label, b.code.describe(), b.key?.icon ?: Icons.Rounded.RadioButtonChecked) { editing = b } }
                if (d.buttons.isNotEmpty()) item { QuietButton("Изнеси като .ir файл", Modifier.fillMaxWidth(), Icons.Rounded.SaveAlt) { export.launch(d.name + ".ir") } }
            }
            item { QuietButton("Изтрий уреда", Modifier.fillMaxWidth().padding(top = 8.dp), Icons.Rounded.Delete, LocalLook.current.danger) { deleting = true } }
        }
        if (d.acTable == null) Bottom { BeamButton("Научи бутон", Modifier.fillMaxWidth(), Icons.Rounded.School) { learning = Teach(null) } }
    }
    if (deleting) Confirm("Да изтрия ли „${d.name}“?", "Уредът ще изчезне и от сцените, в които участва.", "Изтрий", { deleting = false }) { vm.home(); vm.update { it.removeDevice(id) } }
    editing?.let { b ->
        ButtonSheet(vm, d, b, { editing = null }, onLearn = { editing = null; learning = Teach(b) },
            onSave = { n -> change { x -> x.copy(buttons = x.buttons.map { if (it.id == b.id) n else it }) }; editing = null },
            onDelete = { change { x -> x.copy(buttons = x.buttons.filter { it.id != b.id }) }; vm.update { l -> l.copy(scenes = l.scenes.map { s -> s.copy(steps = s.steps.filter { !(it.deviceId == id && it.buttonId == b.id) }) }) }; editing = null })
    }
    learning?.let { t -> LearnSheet(vm, d, t.button, { learning = null }) { n -> change { x -> x.copy(buttons = if (x.buttons.any { it.id == n.id }) x.buttons.map { if (it.id == n.id) n else it } else x.buttons + n) } } }
}

private class Teach(val button: SavedButton?)

@Composable
private fun ButtonSheet(vm: MainViewModel, d: SavedDevice, b: SavedButton, onDismiss: () -> Unit, onLearn: () -> Unit, onSave: (SavedButton) -> Unit, onDelete: () -> Unit) {
    var label by remember { mutableStateOf(b.label) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(label, "Надпис на бутона") { label = it }
            Waveform(b.code); Text(b.code.describe(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton("Пробвай", Modifier.weight(1f), Icons.Rounded.PlayArrow) { vm.tap(b.code) }; QuietButton("Научи пак", Modifier.weight(1f), Icons.Rounded.School, onClick = onLearn) }
            QuietButton("Изтрий бутона", Modifier.fillMaxWidth(), Icons.Rounded.Delete, LocalLook.current.danger, onClick = onDelete)
            BeamButton("Запази", Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = label.isNotBlank()) { onSave(b.copy(label = label.trim())) }
        }
    }
}

/** Имената, които се предлагат при учене, според вида на уреда. */
private fun suggestions(c: Category): List<Key> = when (c) {
    Category.TV, Category.STB, Category.STREAMING, Category.PROJECTOR, Category.DISC, Category.DISPLAY -> listOf(Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.MUTE, Key.CH_UP, Key.CH_DOWN, Key.SOURCE) + Key.DPAD + listOf(Key.BACK, Key.HOME, Key.MENU, Key.EXIT, Key.INFO, Key.GUIDE) + Key.DIGITS + Key.COLORS + Key.MEDIA
    Category.AUDIO -> listOf(Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.MUTE, Key.SOURCE, Key.BLUETOOTH, Key.USB, Key.RADIO, Key.BASS_UP, Key.BASS_DOWN) + Key.MEDIA
    Category.LED -> listOf(Key.POWER_ON, Key.POWER_OFF, Key.BRIGHT_UP, Key.BRIGHT_DOWN, Key.WHITE, Key.RED, Key.GREEN, Key.BLUE, Key.YELLOW, Key.ORANGE, Key.PURPLE, Key.PINK, Key.CYAN)
    Category.FAN, Category.AIR, Category.HEATER, Category.AC -> listOf(Key.POWER, Key.SPEED_UP, Key.SPEED_DOWN, Key.SPEED, Key.SWING, Key.TIMER, Key.TEMP_UP, Key.TEMP_DOWN, Key.AUTO, Key.TURBO, Key.ECO, Key.LIGHT)
    Category.VACUUM -> listOf(Key.POWER, Key.PLAY_PAUSE, Key.DOCK, Key.CLEAN, Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.TIMER)
    Category.CAMERA -> listOf(Key.PHOTO, Key.VIDEO_REC, Key.ZOOM, Key.ZOOM_OUT)
    Category.OTHER -> listOf(Key.POWER, Key.PLAY_PAUSE, Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.OK, Key.TIMER, Key.LIGHT)
}

/** Записва бутони един след друг, без да се затваря. */
@Composable
private fun LearnSheet(vm: MainViewModel, d: SavedDevice, target: SavedButton?, onDismiss: () -> Unit, onSave: (SavedButton) -> Unit) {
    val st by vm.blaster.state.collectAsState()
    var code by remember { mutableStateOf<IrCode?>(null) }; var attempt by remember { mutableIntStateOf(0) }; var note by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf(target?.label ?: "") }; var key by remember { mutableStateOf(target?.key) }; var saved by remember { mutableStateOf<String?>(null) }
    if (code == null && st is BlasterState.Ready) LaunchedEffect(attempt) {
        when (val h = vm.listen(60_000)) {
            is MainViewModel.Heard.Code -> { code = h.code; note = null }
            MainViewModel.Heard.Nothing -> { note = "Не чух сигнал. Доближи дистанционното на 1–5 см."; attempt++ }
            MainViewModel.Heard.Noise -> { note = "Сигналът беше непълен. Натисни пак, кратко."; attempt++ }
            is MainViewModel.Heard.Error -> note = h.text
        }
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val c = code
            if (st !is BlasterState.Ready) { Text("Включи IR предавателя в телефона.", style = MaterialTheme.typography.titleMedium); BlasterPill(vm) }
            else if (c == null) {
                saved?.let { Text("Записан: $it", color = LocalLook.current.ok, style = MaterialTheme.typography.titleSmall) }
                ListeningPulse(); Text(if (saved == null) "Натисни бутона на старото дистанционно" else "Натисни следващия бутон", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(note ?: "Насочи го към върха на предавателя, на 1–5 см.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                if (saved != null) QuietButton("Готово", Modifier.fillMaxWidth(), Icons.Rounded.Check, onClick = onDismiss)
            } else {
                Text("Чух го", style = MaterialTheme.typography.titleLarge); Waveform(c); Text(c.describe(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val twin = d.buttons.firstOrNull { it.code == c && it.id != target?.id }
                if (twin != null) Text("Същият сигнал вече е записан като „${twin.label}“.", color = LocalLook.current.accent.b, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton("Пробвай", Modifier.weight(1f), Icons.Rounded.PlayArrow) { vm.tap(c) }; QuietButton("Отново", Modifier.weight(1f), Icons.Rounded.Refresh) { code = null; attempt++ } }
                Field(label, "Какъв е този бутон?") { label = it; key = Key.entries.firstOrNull { k -> k.bg.equals(it.trim(), true) } }
                if (target == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val have = d.buttons.mapNotNull { it.key }.toSet()
                    for (k in suggestions(d.category).filter { it !in have }) FilterChip(key == k, { key = k; label = k.bg }, { Text(k.bg) }, shape = CircleShape)
                }
                BeamButton("Запази", Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = label.isNotBlank()) {
                    onSave(SavedButton(label.trim(), c, key?.takeIf { k -> d.buttons.none { it.key == k && it.id != target?.id } }, target?.id ?: newId()))
                    if (target != null) onDismiss() else { saved = label.trim(); label = ""; key = null; code = null; attempt++ }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- сцени

private val WAITS = listOf(300L to "0,3 сек", 500L to "0,5 сек", 1000L to "1 сек", 2000L to "2 сек", 5000L to "5 сек", 10_000L to "10 сек", 20_000L to "20 сек")

@Composable
fun SceneScreen(vm: MainViewModel, id: String?) {
    val lib by vm.library.collectAsState()
    var s by remember { mutableStateOf(lib.scenes.firstOrNull { it.id == id } ?: Scene(name = "")) }
    var adding by remember { mutableStateOf(false) }; var deleting by remember { mutableStateOf(false) }
    fun text(x: SceneStep): Pair<String, String> { val d = lib.device(x.deviceId); val ac = x.ac
        return (d?.name ?: "Изтрит уред") to when { ac != null -> if (ac.power) "${ac.mode.bg}, ${ac.temp}°, ${fanLabel(ac.fan).lowercase()}" else "Изключи"; else -> d?.buttons?.firstOrNull { it.id == x.buttonId }?.label ?: "Изтрит бутон" } }
    fun move(i: Int, by: Int) { val l = s.steps.toMutableList(); val x = l.removeAt(i); l.add(i + by, x); s = s.copy(steps = l) }
    Column(Modifier.fillMaxSize()) {
        TopBar(if (id == null) "Нова сцена" else "Промени сцената", "Няколко уреда с едно докосване", { vm.back() }) { if (id != null) IconButton({ deleting = true }) { Icon(Icons.Rounded.Delete, "Изтрий сцената", tint = LocalLook.current.danger) } }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Edge, 4.dp, Edge, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Field(s.name, "Име, например „Филмова вечер“") { s = s.copy(name = it) } }
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((k, v) in SCENE_ICONS) FilterChip(s.icon == k, { s = s.copy(icon = k, name = s.name.ifBlank { v.first }) }, { Text(v.first) }, leadingIcon = { Icon(v.second, null, Modifier.size(18.dp)) }, shape = CircleShape) } }
            item { Section("Стъпки") }
            if (s.steps.isEmpty()) item { Text("Добави какво да се случи: телевизорът се включва, звукът се пуска, климатикът минава на 23°.", Modifier.padding(4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(s.steps) { i, x -> val (a, b) = text(x)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(b, style = MaterialTheme.typography.titleMedium); Text(a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton({ move(i, -1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "По-рано") }
                        IconButton({ move(i, 1) }, enabled = i < s.steps.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "По-късно") }
                        IconButton({ s = s.copy(steps = s.steps.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Rounded.Close, "Махни стъпката") }
                    }
                    if (i < s.steps.lastIndex) { val at = WAITS.indexOfFirst { it.first >= x.waitMs }.coerceAtLeast(0)
                        TextButton({ s = s.copy(steps = s.steps.mapIndexed { j, y -> if (j == i) y.copy(waitMs = WAITS[(at + 1) % WAITS.size].first) else y }) }, contentPadding = PaddingValues(0.dp)) { Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("После изчакай ${WAITS[at].second}") } }
                } }
            item { QuietButton("Добави стъпка", Modifier.fillMaxWidth(), Icons.Rounded.Add) { adding = true } }
        }
        Bottom { BeamButton("Запази сцената", Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = s.name.isNotBlank() && s.steps.isNotEmpty()) { val x = s.copy(name = s.name.trim()); vm.update { it.put(x) }; vm.back() } }
    }
    if (adding) StepSheet(lib, { adding = false }) { x -> s = s.copy(steps = s.steps + x); adding = false }
    if (deleting) Confirm("Да изтрия ли „${s.name}“?", "Уредите остават, изчезва само сцената.", "Изтрий", { deleting = false }) { vm.update { it.removeScene(s.id) }; vm.back() }
}

@Composable
private fun StepSheet(lib: Library, onDismiss: () -> Unit, onPick: (SceneStep) -> Unit) {
    var d by remember { mutableStateOf<SavedDevice?>(null) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val x = d
        if (x == null) LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Кой уред?", style = MaterialTheme.typography.titleLarge) }
            items(lib.devices) { RowItem(it.name, it.room, it.category.icon) { d = it } }
        } else if (x.acTable != null) {
            var ac by remember { mutableStateOf(x.acState.copy(power = true)) }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(x.name, style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (m in AcMode.entries) FilterChip(ac.mode == m, { ac = ac.copy(mode = m) }, { Text(m.bg) }, shape = CircleShape) }
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) { FilledTonalIconButton({ ac = ac.copy(temp = maxOf(16, ac.temp - 1)) }) { Icon(Icons.Rounded.Remove, "По-хладно") }; Text("${ac.temp}°", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.displayMedium); FilledTonalIconButton({ ac = ac.copy(temp = minOf(30, ac.temp + 1)) }) { Icon(Icons.Rounded.Add, "По-топло") } }
                BeamButton("Включи с тези настройки", Modifier.fillMaxWidth()) { onPick(SceneStep(x.id, ac = ac)) }; QuietButton("Изключи климатика", Modifier.fillMaxWidth()) { onPick(SceneStep(x.id, ac = ac.copy(power = false))) }
            }
        } else LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Text(x.name, style = MaterialTheme.typography.titleLarge) }
            items(x.buttons) { b -> RowItem(b.label, icon = b.key?.icon ?: Icons.Rounded.RadioButtonChecked) { onPick(SceneStep(x.id, b.id)) } }
        }
    }
}

// ---------------------------------------------------------------- настройки

@Composable
private fun Switched(title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) = RowItem(title, text, trailing = { Switch(on, onChange) }) { onChange(!on) }

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val lib by vm.library.collectAsState(); val s = lib.settings; val st by vm.blaster.state.collectAsState()
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val update by vm.updater.state.collectAsState()
    var pending by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Library.encode(lib).toByteArray()) } }.isSuccess }; vm.say(if (ok) "Архивът е записан." else "Архивът не се записа.") } }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { val t = withContext(Dispatchers.IO) { readText(ctx, uri) }; if (t == null) vm.say("Файлът не може да се прочете.") else if (lib.devices.isEmpty()) vm.restore(t) else pending = t } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Настройки", onBack = { vm.back() }, vm = vm)
        LazyColumn(contentPadding = PaddingValues(Edge, 4.dp, Edge, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Section("Как държиш телефона") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Segments(HoldMode.entries.map { it.bg }, s.hold.ordinal) { vm.hold(HoldMode.entries[it]) }
                    Text(when (s.hold) {
                        HoldMode.AUTO -> "Обърни телефона с предавателя към уреда и екранът се завърта сам. Бутонът със стрелките горе го обръща ръчно."
                        HoldMode.FLIPPED -> "Екранът е винаги обърнат: предавателят сочи напред, към уреда."
                        HoldMode.NORMAL -> "Екранът не се обръща. Удобно е, ако ползваш удължител за предавателя."
                    }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Section("Външен вид") }
            item { Segments(ThemeMode.entries.map { it.bg }, s.theme.ordinal) { i -> vm.settings { it.copy(theme = ThemeMode.entries[i]) } } }
            item { Row(Modifier.fillMaxWidth()) { ACCENTS.forEachIndexed { i, a ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.RadioButton) { vm.settings { it.copy(accent = i) } }.padding(horizontal = 2.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Look(a, true).beam), contentAlignment = Alignment.Center) { if (i == s.accent) Icon(Icons.Rounded.Check, null, tint = LocalLook.current.onBeam) }
                    Spacer(Modifier.height(4.dp)); WholeText(a.title, MaterialTheme.typography.labelSmall, lines = 1)
                } } } }
            item { Section("Анимация при отваряне") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (o in OpenStyle.entries) FilterChip(s.opening == o, { vm.settings { it.copy(opening = o) }; vm.play(o) }, { Text(o.bg) }, shape = CircleShape)
                    }
                    Text(s.opening.about + if (s.opening == OpenStyle.NONE) "" else " Докосни екрана, за да я прескочиш.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Section("Управление") }
            item { Switched("Вибрация при натискане", "Усещаш всеки изпратен сигнал", s.haptics) { v -> vm.settings { it.copy(haptics = v) } } }
            item { Switched("Повтаряй при задържане", "За звук, канали, стрелки и градуси", s.repeatHold) { v -> vm.settings { it.copy(repeatHold = v) } } }
            item { Switched("Странични бутони за звука", "Докато е отворено дистанционно със звук", s.volumeKeys) { v -> vm.settings { it.copy(volumeKeys = v) } } }
            item { Switched("Екранът да не угасва", "Докато е отворено дистанционно", s.keepScreenOn) { v -> vm.settings { it.copy(keepScreenOn = v) } } }
            item { Section("Архив") }
            item { RowItem("Запази архив", "Уредите, сцените и настройките в един файл", Icons.Rounded.SaveAlt) { save.launch("lach-arhiv.json") } }
            item { RowItem("Възстанови от архив", "Замества всичко в приложението", Icons.Rounded.Restore) { load.launch(arrayOf("*/*")) } }
            item { Section("Предавател") }
            item { RowItem(when (val x = st) { is BlasterState.Ready -> x.model; is BlasterState.Failed -> "Няма връзка"; BlasterState.NeedsPermission -> "Чака разрешение"; BlasterState.Connecting -> "Свързване…"; else -> "Не е включен" },
                when (val x = st) { is BlasterState.Ready -> "USB ${x.usbId}, фърмуер ${x.identity}"; is BlasterState.Failed -> x.reason; else -> null }, Icons.Rounded.Usb) }
            item { RowItem("Пробен сигнал", "Гледай върха на предавателя през камерата на друг телефон: трябва да премигне в бяло или лилаво", Icons.Rounded.Sensors) {
                scope.launch { if (vm.press(IrCode.Parsed(Proto.NEC, 0x00, 0x00))) vm.say("Пробният сигнал е изпратен.") } } }
            item { Section("Обновяване") }
            if (update.release != null) item { UpdateCard(vm) }
            item { Switched("Проверявай за нова версия", "Веднъж на ден, когато отвориш „Лъч“", s.updates) { v -> vm.settings { it.copy(updates = v) } } }
            item { RowItem("Провери сега", when (val u = update) {
                Update.Checking -> "Проверявам…"; Update.Latest -> "Имаш последната версия."
                is Update.Failed -> if (u.release == null) u.text else null
                else -> "Инсталирана е ${bg.lach.remote.BuildConfig.VERSION_NAME}"
            }, Icons.Rounded.Refresh) { vm.checkUpdate() } }
            item { Section("Поверителност") }
            item { RowItem("Данните ти остават в телефона", "Интернет се ползва само за нови версии: „Лъч“ чете един файл от GitHub, който вижда IP адреса ти, както всеки сайт. За уредите и телефона не се изпраща нищо. Няма достъп до местоположение, контакти и файлове.", Icons.Rounded.Shield) }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    // от картината за иконата се вижда средната част, както я изрязва и телефонът
                    Image(painterResource(bg.lach.remote.R.mipmap.ic_launcher_art), null, Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).scale(1.5f))
                    Column { Text("Лъч", style = MaterialTheme.typography.titleLarge); Text("Версия ${bg.lach.remote.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item { Text("Кодове: Flipper-IRDB (CC0), SmartIR (MIT) и сигнали, създадени с IRremoteESP8266. Шрифт: Manrope (OFL).", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    pending?.let { t -> Confirm("Да заменя ли всичко?", "Сегашните ${lib.devices.size} уреда и ${lib.scenes.size} сцени ще бъдат заменени с тези от архива.", "Замени", { pending = null }) { vm.restore(t) } }
}
