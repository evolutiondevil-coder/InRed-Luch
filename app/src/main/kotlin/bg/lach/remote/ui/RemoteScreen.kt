package bg.lach.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import bg.lach.core.*
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen

@Composable
fun RemoteScreen(vm: MainViewModel, id: String) {
    val lib by vm.library.collectAsState(); val d = lib.device(id)
    if (d == null) { LaunchedEffect(Unit) { vm.home() }; return }
    val view = LocalView.current
    DisposableEffect(d, lib.settings.keepScreenOn) { vm.volumeTarget = d.takeIf { it.button(Key.VOL_UP) != null }; view.keepScreenOn = lib.settings.keepScreenOn; onDispose { vm.volumeTarget = null; view.keepScreenOn = false } }
    Column(Modifier.fillMaxSize()) {
        TopBar(d.name, listOf(d.room, d.brand).filter { it.isNotBlank() }.joinToString(" · "), { vm.back() }) { Status(vm); IconButton({ vm.open(Screen.Edit(id)) }) { Icon(Icons.Rounded.Edit, "Промени уреда") } }
        if (d.acTable != null) {
            val t = background(d.acTable) { vm.table(d)?.also { it.keep() } }
            if (t == null) Waiting("Зареждане…") else AcPad(t, d.acState, { vm.setAc(d, it) }, { vm.acExtra(d, it) })
        } else if (d.buttons.isEmpty()) Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("Тук още няма бутони.", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(16.dp)); BeamButton("Научи първия бутон", icon = Icons.Rounded.School) { vm.open(Screen.Edit(id)) }
        } else RemotePad(d) { b, fresh -> vm.press(b.code, fresh) }
    }
}

class Pair2(val up: Key, val down: Key, val label: String, val icon: ImageVector?)

val ROCKERS = listOf(
    Pair2(Key.VOL_UP, Key.VOL_DOWN, "Звук", null), Pair2(Key.CH_UP, Key.CH_DOWN, "Канал", null), Pair2(Key.TEMP_UP, Key.TEMP_DOWN, "Градуси", null), Pair2(Key.SPEED_UP, Key.SPEED_DOWN, "Скорост", null),
    Pair2(Key.BRIGHT_UP, Key.BRIGHT_DOWN, "Яркост", null), Pair2(Key.BASS_UP, Key.BASS_DOWN, "Бас", null), Pair2(Key.TREBLE_UP, Key.TREBLE_DOWN, "Високи", null), Pair2(Key.ZOOM, Key.ZOOM_OUT, "Мащаб", null),
    Pair2(Key.KEYSTONE_UP, Key.KEYSTONE_DOWN, "Трапец", null), Pair2(Key.FOCUS_UP, Key.FOCUS_DOWN, "Фокус", null),
)

typealias Press = suspend (SavedButton, Boolean) -> Unit

/** Подрежда всяко дистанционно според бутоните, които наистина има. */
@Composable
fun RemotePad(d: SavedDevice, press: Press) {
    val by = remember(d.buttons) { d.buttons.mapNotNull { b -> b.key?.let { it to b } }.toMap() }
    val digits = Key.DIGITS.count { it in by } >= 5
    val main = by.keys.count { it !in Key.DIGITS } >= 3
    val led = d.category == Category.LED
    val tabs = buildList { if (main) add("Основни"); if (digits) add("Цифри"); add("Всички") }
    var tab by remember(d.id) { mutableStateOf(tabs.first()) }
    if (tab !in tabs) tab = tabs.first()
    Column(Modifier.fillMaxSize()) {
        if (tabs.size > 1) Segments(tabs, tabs.indexOf(tab), Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { tab = tabs[it] }
        // Късите дистанционни стоят по средата, където стига палецът.
        BoxWithConstraints(Modifier.weight(1f)) { val h = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = h).padding(horizontal = 20.dp).padding(top = 12.dp).bottomSafe().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            when (tab) {
                "Основни" -> MainKeys(d, by, led, press)
                "Цифри" -> Digits(by, press)
                else -> KeyGrid(d.buttons, press)
            }
        } }
    }
}

@Composable
private fun RowScope.Slot(b: SavedButton?, press: Press, modifier: Modifier = Modifier, beam: Boolean = false, label: Boolean = true) {
    if (b == null) { Spacer(modifier.weight(1f)); return }
    val k = b.key
    RemoteKey(b.label, modifier.weight(1f).height(64.dp), k?.icon, brush = if (beam) LocalLook.current.beam else null, showLabel = label || k?.icon == null, hold = k?.holds == true) { press(b, it) }
}

@Composable
private fun ColumnScope.MainKeys(d: SavedDevice, by: Map<Key, SavedButton>, led: Boolean, press: Press) {
    val used = HashSet<Key>()
    fun take(k: Key): SavedButton? = by[k]?.also { used += k }
    // захранване и източник
    val power = if (Key.POWER in by) listOf(Key.POWER) else listOf(Key.POWER_ON, Key.POWER_OFF).filter { it in by }
    val top = listOf(Key.SOURCE, Key.TV, Key.MUTE).filter { it in by }
    if (power.isNotEmpty() || top.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (k in power) Slot(take(k), press, beam = k != Key.POWER_OFF)
        for (k in top) Slot(take(k), press)
    }
    // стрелки
    if (Key.DPAD.count { it in by } >= 4) {
        val dp = Key.DPAD.associateWith { take(it) }
        Dpad(dp, press)
        val nav = listOf(Key.BACK, Key.HOME, Key.MENU, Key.EXIT, Key.INFO, Key.GUIDE).filter { it in by }
        for (row in nav.chunked(if (nav.size == 4) 4 else 3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (k in row) Slot(take(k), press); repeat((if (nav.size == 4) 4 else 3) - row.size) { if (nav.size > 3) Spacer(Modifier.weight(1f)) } }
    }
    // двойки + и −
    val pairs = ROCKERS.filter { it.up in by && it.down in by }
    for (row in pairs.chunked(3)) if (row.size == 1) row[0].let { WideRocker(it.label, take(it.up)!!, take(it.down)!!, press) } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (p in row) Rocker(p.label, take(p.up)!!, take(p.down)!!, press) }
    // цветове
    val sw = by.keys.filter { it.swatch != null }
    if (led && sw.isNotEmpty()) for (row in sw.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (k in row) Swatch(k, take(k)!!, press, 64); repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } }
    // медия
    val media = Key.MEDIA.filter { it in by }
    if (media.isNotEmpty()) for (row in media.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (k in row) Slot(take(k), press, label = false) }
    if (!led) { val col = Key.COLORS.filter { it in by }; if (col.size >= 3) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (k in col) Swatch(k, take(k)!!, press, 48) } }
    // останалите познати функции; при LED - всичко
    val rest = d.buttons.filter { b -> if (led) b.key == null || b.key !in used else b.key != null && b.key !in used && b.key !in Key.DIGITS && b.key != Key.DASH }
    if (rest.isNotEmpty()) KeyGrid(if (led) rest else rest.take(24), press)
}

@Composable
private fun RowScope.Swatch(k: Key, b: SavedButton, press: Press, h: Int) {
    val c = k.swatch!!
    RemoteKey(b.label, Modifier.weight(1f).height(h.dp), shape = RoundedCornerShape(18.dp), brush = SolidColor(c), tint = if (c.luminance() > 0.4f) Color(0xFF17100C) else Color.White) { press(b, it) }
}

@Composable
private fun WideRocker(label: String, up: SavedButton, down: SavedButton, press: Press) { val shape = RoundedCornerShape(28.dp)
    Row(Modifier.fillMaxWidth().height(76.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, edgeLight(), shape), verticalAlignment = Alignment.CenterVertically) {
        RemoteKey(down.label, Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Remove, shape, hold = true, iconSize = 30.dp, plain = true) { press(down, it) }
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        RemoteKey(up.label, Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Add, shape, hold = true, iconSize = 30.dp, plain = true) { press(up, it) }
    } }

@Composable
private fun RowScope.Rocker(label: String, up: SavedButton, down: SavedButton, press: Press) = Column(Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, edgeLight(), RoundedCornerShape(28.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
    RemoteKey(up.label, Modifier.fillMaxWidth().height(72.dp), if (up.key == Key.CH_UP) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.Add, RoundedCornerShape(28.dp), hold = true, iconSize = 30.dp, plain = true) { press(up, it) }
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    RemoteKey(down.label, Modifier.fillMaxWidth().height(72.dp), if (down.key == Key.CH_DOWN) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.Remove, RoundedCornerShape(28.dp), hold = true, iconSize = 30.dp, plain = true) { press(down, it) }
}

@Composable
private fun ColumnScope.Dpad(k: Map<Key, SavedButton?>, press: Press) {
    Box(Modifier.align(Alignment.CenterHorizontally).size(256.dp).clip(CircleShape).background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.surfaceContainerHigh))).border(1.dp, edgeLight(), CircleShape)) {
        @Composable fun Arrow(key: Key, at: Alignment, wide: Boolean) { val b = k[key] ?: return
            RemoteKey(b.label, Modifier.align(at).size(if (wide) 112.dp else 76.dp, if (wide) 76.dp else 112.dp), key.icon, RoundedCornerShape(36.dp), showLabel = false, hold = true, iconSize = 40.dp, plain = true) { press(b, it) } }
        Arrow(Key.UP, Alignment.TopCenter, true); Arrow(Key.DOWN, Alignment.BottomCenter, true); Arrow(Key.LEFT, Alignment.CenterStart, false); Arrow(Key.RIGHT, Alignment.CenterEnd, false)
        k[Key.OK]?.let { b -> RemoteKey("OK", Modifier.align(Alignment.Center).size(92.dp), shape = CircleShape, brush = LocalLook.current.beam) { press(b, it) } }
    }
}

@Composable
private fun Digits(by: Map<Key, SavedButton>, press: Press) {
    val order = listOf(Key.N1, Key.N2, Key.N3, Key.N4, Key.N5, Key.N6, Key.N7, Key.N8, Key.N9, Key.DASH, Key.N0, Key.LAST)
    for (row in order.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (k in row) { val b = by[k]
        if (b == null) Spacer(Modifier.weight(1f)) else RemoteKey(b.label, Modifier.weight(1f).height(76.dp), k.icon.takeIf { k == Key.LAST }, showLabel = true) { press(b, it) } } }
    val p = ROCKERS.take(2).filter { it.up in by && it.down in by }
    if (p.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { for (x in p) Rocker(x.label, by.getValue(x.up), by.getValue(x.down), press) }
}

@Composable
private fun KeyGrid(buttons: List<SavedButton>, press: Press) {
    for (row in buttons.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (b in row) Slot(b, press); repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } }
}
