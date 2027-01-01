package bg.lach.remote.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import bg.lach.core.*
import bg.lach.remote.BlasterState
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Phase { READY, ASK, AUTO, CONFIRM, DONE }

/** Общият екран за пробване на кодове един след друг. */
@Composable
private fun Scanner(vm: MainViewModel, count: Int, hint: (Int) -> String, question: String, send: suspend (Int) -> Boolean, onFound: (Int) -> Unit, header: @Composable (enabled: Boolean) -> Unit) {
    var phase by remember { mutableStateOf(Phase.READY) }
    var at by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope(); val c = MaterialTheme.colorScheme
    fun go(i: Int) { if (i >= count) { phase = Phase.DONE; return }; at = i; scope.launch { phase = if (send(i)) Phase.ASK else Phase.READY } }
    if (phase == Phase.AUTO) LaunchedEffect(Unit) {
        while (at < count) { if (!send(at)) { phase = Phase.READY; return@LaunchedEffect }; delay(1200); if (at + 1 >= count) break; at++ }
        phase = Phase.DONE
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            header(phase != Phase.AUTO)
            Spacer(Modifier.height(20.dp))
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                val beam = LocalLook.current.beam; val part by animateFloatAsState(if (count == 0) 0f else (at + 1f) / count, label = "part")
                val track = c.surfaceContainerHigh
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    val st = Stroke(14.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(track, -90f, 360f, false, style = st)
                    drawArc(beam, -90f, 360f * part, false, style = st)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${at + 1}", style = MaterialTheme.typography.displayLarge); Text("от $count", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant) }
            }
            Spacer(Modifier.height(12.dp))
            Text(hint(at), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text(when (phase) {
                Phase.READY -> "Насочи предавателя към уреда от 1–3 метра."
                Phase.ASK -> question
                Phase.AUTO -> "Гледай уреда. Натисни „Стоп“ веднага щом реагира."
                Phase.CONFIRM -> "Пробвай последните кодове, за да намерим точния."
                Phase.DONE -> "Кодовете свършиха. Пробвай отново по-отблизо или научи бутоните от старото дистанционно."
            }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (phase == Phase.CONFIRM) for (i in at downTo maxOf(0, at - 4)) {
                Spacer(Modifier.height(8.dp))
                RowItem("Код ${i + 1}", hint(i), trailing = { Row { IconButton({ scope.launch { send(i) } }) { Icon(Icons.AutoMirrored.Rounded.Send, "Пробвай код ${i + 1}") }; TextButton({ onFound(i) }) { Text("Този е") } } })
            }
            Spacer(Modifier.height(16.dp))
        }
        Bottom {
            when (phase) {
                Phase.READY -> { BeamButton("Пробвай код ${at + 1}", Modifier.fillMaxWidth(), Icons.AutoMirrored.Rounded.Send) { go(at) }; QuietButton("Пробвай всички автоматично", Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow) { phase = Phase.AUTO } }
                Phase.ASK -> {
                    BeamButton("Да, реагира", Modifier.fillMaxWidth(), Icons.Rounded.Check) { onFound(at) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuietButton("Пак", Modifier.weight(1f), Icons.Rounded.Refresh) { go(at) }; QuietButton("Не, следващ", Modifier.weight(1.6f), Icons.Rounded.SkipNext) { go(at + 1) } }
                    TextButton({ at = minOf(at + 1, count - 1); phase = Phase.AUTO }, Modifier.fillMaxWidth()) { Text("Продължи автоматично") }
                }
                Phase.AUTO -> BeamButton("Стоп, реагира!", Modifier.fillMaxWidth().heightIn(min = 96.dp), Icons.Rounded.PanTool) { phase = Phase.CONFIRM }
                Phase.CONFIRM -> QuietButton("Не е никой от тях, продължи", Modifier.fillMaxWidth()) { at = minOf(at + 1, count - 1); phase = Phase.AUTO }
                Phase.DONE -> { BeamButton("Започни отначало", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { at = 0; phase = Phase.READY }; QuietButton("Към другите начини", Modifier.fillMaxWidth()) { vm.back() } }
            }
        }
    }
}

@Composable
fun ScanScreen(vm: MainViewModel, category: Category, brand: String?) {
    var test by remember { mutableStateOf(Key.POWER) }
    val list = background(category, brand, test) { vm.data.codes.await().candidates(category, brand, test) }
    val tests = background(category, brand) { val db = vm.data.codes.await(); listOf(Key.POWER, Key.MUTE, Key.VOL_UP, Key.MENU, Key.LIGHT, Key.PLAY).filter { db.candidates(category, brand, it).isNotEmpty() } }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        TopBar(brand ?: "Автоматично търсене", category.bg, { vm.back() }, vm)
        if (list == null || tests == null) { Waiting("Подреждам кодовете…"); return@Column }
        if (tests.isNotEmpty() && test !in tests) { LaunchedEffect(tests) { test = tests.first() }; return@Column }
        if (list.isEmpty()) { Text("За този уред няма пробен код. Избери точен модел или научи бутоните.", Modifier.padding(24.dp)); return@Column }
        key(test) {
            Scanner(vm, list.size, { i -> list[i].remotes.map { it.brand }.filter { it.isNotEmpty() }.distinct().take(3).joinToString(", ").ifEmpty { "Обща марка" } }, "Реагира ли уредът?",
                send = { vm.press(list[it].code) },
                onFound = { i -> scope.launch { vm.open(Screen.Preview(vm.data.codes.await().variants(list[i].remotes))) } }) { on ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                    for (k in tests) FilterChip(test == k, { test = k }, { Text(k.bg) }, enabled = on, shape = CircleShape)
                }
            }
        }
    }
}

@Composable
fun AcScanScreen(vm: MainViewModel, brand: String?) {
    val list = background(brand) { vm.data.ac.await().candidates(brand) }
    Column(Modifier.fillMaxSize()) {
        TopBar(brand ?: "Автоматично търсене", "Климатик", { vm.back() }, vm)
        if (list == null) { Waiting("Подреждам кодовете…"); return@Column }
        val probe = AcState(true, AcMode.COOL, 24)
        Scanner(vm, list.size, { i -> list[i].let { t -> (listOf(t.title) + t.models.take(2)).joinToString(" · ") } }, "Включи ли се климатикът, или поне изписука ли?",
            send = { i -> val t = list[i]; vm.sendAc(t, AcState(false), t.fit(probe)) },
            onFound = { i -> vm.open(Screen.AcPreview(listOf(list[i]) + list.filterIndexed { j, _ -> j != i }, probe)) }) {
            Text("Всеки код включва климатика на охлаждане, 24°.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** Вълни, които се събират към предавателя, докато слуша. */
@Composable
fun ListeningPulse(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "listen").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "t")
    val a = LocalLook.current.accent; val beam = LocalLook.current.beam
    Canvas(modifier.size(220.dp)) {
        val r = size.minDimension / 2
        for (i in 0..2) { val p = 1f - (t + i / 3f) % 1f; drawCircle(a.a.copy(alpha = (1 - p) * 0.55f), r * (0.18f + 0.8f * p), style = Stroke(3.dp.toPx())) }
        drawCircle(beam, r * 0.18f)
    }
}

/** Рисува самия сигнал: импулсите са плътни, паузите са празни. */
@Composable
fun Waveform(code: IrCode, modifier: Modifier = Modifier) {
    val t = remember(code) { when (code) { is IrCode.Raw -> code.t; is IrCode.Parsed -> code.press().timings.toList() }.take(140) }
    val brush = LocalLook.current.beam
    Canvas(modifier.fillMaxWidth().height(48.dp)) {
        val total = t.sumOf { minOf(it, 6000) }.coerceAtLeast(1); var x = 0f
        for ((i, v) in t.withIndex()) { val w = minOf(v, 6000) * size.width / total; if (i % 2 == 0) drawRect(brush, Offset(x, 0f), Size(maxOf(w, 1f), size.height)); x += w }
    }
}

@Composable
fun NeedBlaster(vm: MainViewModel) = Centered {
    AimPicture(Modifier.fillMaxWidth(0.6f)); Spacer(Modifier.height(24.dp))
    Text("Включи IR предавателя в USB порта на телефона.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center); Spacer(Modifier.height(16.dp)); BlasterPill(vm)
}

private class Group(val brand: String, val category: Category, val remotes: List<DbRemote>)

@Composable
fun IdentifyScreen(vm: MainViewModel, category: Category?) {
    val st by vm.blaster.state.collectAsState()
    val codes = remember { mutableStateListOf<IrCode>() }
    var listening by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf<String?>(null) }
    var groups by remember { mutableStateOf<List<Group>>(emptyList()) }
    var acs by remember { mutableStateOf<List<AcMatch>>(emptyList()) }
    val scope = rememberCoroutineScope()
    if (listening && st is BlasterState.Ready) LaunchedEffect(codes.size) {
        when (val h = vm.listen(60_000)) {
            is MainViewModel.Heard.Code -> {
                val db = vm.data.codes.await(); val next = codes.toList() + h.code
                val m = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { db.identify(next, 400) }
                val a = if (codes.isEmpty() && (category == null || category == Category.AC)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { vm.data.ac.await().identify(h.code) } else emptyList()
                if (m.isEmpty() && a.isEmpty() && codes.isNotEmpty()) { note = "Този бутон не се среща заедно с предишния. Остават старите резултати."; listening = false; return@LaunchedEffect }
                groups = m.map { it.remote }.groupBy { it.brand to it.category }.map { (k, v) -> Group(k.first, k.second, db.variants(v)) }.sortedByDescending { it.category == category }
                acs = a; codes += h.code; note = null
            }
            MainViewModel.Heard.Nothing -> note = "Не чух сигнал. Доближи дистанционното на 1–5 см до предавателя."
            MainViewModel.Heard.Noise -> note = "Сигналът беше непълен. Натисни бутона кратко и отново."
            is MainViewModel.Heard.Error -> note = h.text
        }
        listening = false
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Познай уреда", category?.bg, { vm.back() }, vm, strip = st is BlasterState.Ready)
        if (st !is BlasterState.Ready) { NeedBlaster(vm); return@Column }
        if (listening) {
            Centered(Modifier.weight(1f)) {
                ListeningPulse(); Spacer(Modifier.height(24.dp))
                Text(if (codes.isEmpty()) "Насочи старото дистанционно към върха на предавателя и натисни „Вкл/Изкл“" else "Сега натисни друг бутон, например „Звук +“", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp)); Text("Дръж го на 1–5 см. Натисни кратко, веднъж.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Edge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            note?.let { n -> item { Text(n, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(8.dp)) } }
            if (codes.isNotEmpty()) item { Column(Modifier.padding(8.dp)) { Waveform(codes.last()); Spacer(Modifier.height(6.dp)); Text(codes.last().describe(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            if (acs.isNotEmpty()) {
                fun open(m: AcMatch) = vm.open(Screen.AcPreview(listOf(m.table) + acs.filter { it !== m }.map { it.table }, m.state))
                fun name(m: AcMatch) = (listOf(m.table.title) + m.table.models.take(1)).joinToString(" · ")
                val sure = acs.filter { it.exact }.ifEmpty { acs.take(1) }; val rest = acs.filter { it !in sure }.take(6)
                item { Section(if (acs[0].exact) "Намерих климатика" else "Най-близък климатик") }
                items(sure) { m -> RowItem(name(m), if (m.state.power) "Чух: ${m.state.mode.bg.lowercase()}, ${m.state.temp}°, ${fanLabel(m.state.fan).lowercase()}" else "Чух: изключване", Category.AC.icon, highlight = m === acs[0]) { open(m) } }
                if (rest.isNotEmpty()) item { Section("Ако не работи, пробвай и тези") }
                items(rest) { m -> RowItem(name(m), icon = Category.AC.icon) { open(m) } }
            }
            if (groups.isNotEmpty()) {
                item { Section(if (groups.size == 1) "Намерих го" else "Възможни уреди") }
                items(groups) { g -> RowItem("${g.category.bg} ${g.brand}".trim(), if (g.remotes.size == 1) "1 дистанционно, ${g.remotes[0].size} бутона" else "${g.remotes.size} дистанционни", g.category.icon, highlight = g === groups[0] && acs.isEmpty()) { vm.open(Screen.Preview(g.remotes)) } }
            }
            if (codes.isNotEmpty() && groups.isEmpty() && acs.isEmpty()) item { Text("Този сигнал го няма в базата, но е записан чисто. Можеш да научиш бутоните един по един.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(8.dp)) }
        }
        Bottom {
            when {
                codes.isNotEmpty() && groups.isEmpty() && acs.isEmpty() -> BeamButton("Научи бутоните", Modifier.fillMaxWidth(), Icons.Rounded.School) {
                    val cat = category ?: Category.OTHER; val d = SavedDevice(name = vm.freeName(cat.bg), category = cat, buttons = listOf(SavedButton(Key.POWER.bg, codes.first(), Key.POWER))); vm.saveDevice(d); vm.home(Screen.Edit(d.id)) }
                groups.sumOf { it.remotes.size } > 1 -> BeamButton("Стесни с още един бутон", Modifier.fillMaxWidth(), Icons.Rounded.FilterAlt) { note = null; listening = true }
            }
            QuietButton(if (codes.isEmpty()) "Опитай пак" else "Започни отначало", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { scope.launch { codes.clear(); groups = emptyList(); acs = emptyList(); note = null; listening = true } }
        }
    }
}

// ---------------------------------------------------------------- проба преди запазване

@Composable
private fun Pager(at: Int, count: Int, what: String, onMove: (Int) -> Unit) {
    if (count < 2) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onMove(at - 1) }, enabled = at > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Предишен вариант") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text("Вариант ${at + 1} от $count", style = MaterialTheme.typography.titleSmall); if (what.isNotBlank()) Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        IconButton({ onMove(at + 1) }, enabled = at < count - 1) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Следващ вариант") }
    }
}

@Composable
private fun SaveSheet(vm: MainViewModel, start: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(vm.freeName(start)) }; var room by remember { mutableStateOf("") }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Как да се казва?", style = MaterialTheme.typography.titleLarge)
            NameAndRoom(name, room, vm.library.collectAsState().value.rooms, { name = it }, { room = it })
            BeamButton("Запази", Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = name.isNotBlank()) { onSave(name.trim(), room) }
        }
    }
}

@Composable
fun PreviewScreen(vm: MainViewModel, remotes: List<DbRemote>) {
    var at by remember { mutableIntStateOf(0) }; var saving by remember { mutableStateOf(false) }
    val r = remotes[at]
    val device = background(r) { r.toDevice(vm.data.codes.await().buttons(r), r.category.bg) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Пробвай бутоните", "${r.brand} ${r.model}".trim(), { vm.back() }, vm)
        Pager(at, remotes.size, "${r.size} бутона") { at = it }
        Box(Modifier.weight(1f)) { if (device == null) Waiting("Зареждане…") else key(at) { RemotePad(device) { b, fresh -> vm.press(b.code, fresh) } } }
        Bottom { BeamButton("Работи, запази го", Modifier.fillMaxWidth(), Icons.Rounded.Check, enabled = device != null) { saving = true } }
    }
    if (saving && device != null) SaveSheet(vm, device.name, { saving = false }) { n, room -> val d = device.copy(name = n, room = room); vm.saveDevice(d); vm.home(Screen.Remote(d.id)) }
}

@Composable
fun AcPreviewScreen(vm: MainViewModel, tables: List<AcTable>, start: AcState?) {
    var at by remember { mutableIntStateOf(0) }; var saving by remember { mutableStateOf(false) }
    val t = tables[at]; val scope = rememberCoroutineScope()
    var state by remember(at) { mutableStateOf(t.fit(start ?: AcState())) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Пробвай климатика", t.title, { vm.back() }, vm)
        Pager(at, tables.size, t.models.take(3).joinToString(", ")) { at = it }
        Box(Modifier.weight(1f)) { AcPad(t, state, { new -> val old = state; state = new; if (new.power || old.power) scope.launch { vm.sendAc(t, old, new) } }, { x -> scope.launch { t.extra(x)?.let { vm.transmit(it) } } }) }
        Bottom { BeamButton("Работи, запази го", Modifier.fillMaxWidth(), Icons.Rounded.Check) { saving = true } }
    }
    if (saving) SaveSheet(vm, Category.AC.bg, { saving = false }) { n, room ->
        val d = SavedDevice(name = n, room = room, category = Category.AC, brand = t.title, model = t.models.firstOrNull().orEmpty(), acTable = t.id, acState = state); vm.saveDevice(d); vm.home(Screen.Remote(d.id)) }
}
