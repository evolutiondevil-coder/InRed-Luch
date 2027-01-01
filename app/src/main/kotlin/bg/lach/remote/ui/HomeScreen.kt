package bg.lach.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.lach.core.SavedDevice
import bg.lach.core.Scene
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen

val SCENE_ICONS: Map<String, Pair<String, ImageVector>> = linkedMapOf(
    "movie" to ("Филм" to Icons.Rounded.Movie), "night" to ("Нощ" to Icons.Rounded.Bedtime), "morning" to ("Сутрин" to Icons.Rounded.WbSunny), "music" to ("Музика" to Icons.Rounded.MusicNote),
    "game" to ("Игри" to Icons.Rounded.SportsEsports), "leave" to ("Излизам" to Icons.Rounded.DoorFront), "cool" to ("Прохлада" to Icons.Rounded.AcUnit), "power" to ("Всичко" to Icons.Rounded.PowerSettingsNew),
)

@Composable
fun HomeScreen(vm: MainViewModel) {
    val lib by vm.library.collectAsState()
    var room by remember { mutableStateOf<String?>(null) }
    val rooms = lib.rooms
    if (room != null && room !in rooms) room = null
    val devices = lib.devices.filter { room == null || it.room == room }.sortedByDescending { it.pinned }
    Column(Modifier.fillMaxSize()) {
        // „Готов“ се изписва само ако до логото и името остава място; иначе е само зелената точка
        val roomy = LocalConfiguration.current.screenWidthDp - 174 >= 160 * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth().topSafe().padding(start = Edge, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(42.dp); Spacer(Modifier.width(12.dp))
            Text("Лъч", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, maxLines = 1, softWrap = false)
            Status(vm, pill = roomy)
            IconButton({ vm.open(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Настройки") }
        }
        BlasterStrip(vm)
        if (lib.devices.isEmpty()) { Empty(vm); return@Column }
        val update by vm.updater.state.collectAsState()
        LazyVerticalGrid(GridCells.Adaptive(156.dp), Modifier.weight(1f), contentPadding = PaddingValues(Edge, 8.dp, Edge, 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (update.release != null) item(span = { GridItemSpan(maxLineSpan) }) { UpdateRow(vm) }
            if (!lib.settings.welcomeSeen) item(span = { GridItemSpan(maxLineSpan) }) { AimHint(vm) }
            item(span = { GridItemSpan(maxLineSpan) }) { Scenes(vm, lib.scenes) }
            if (rooms.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(room == null, { room = null }, { Text("Всички") }, shape = CircleShape) }
                    items(rooms) { r -> FilterChip(room == r, { room = if (room == r) null else r }, { Text(r) }, shape = CircleShape) }
                }
            }
            items(devices, key = { it.id }) { DeviceCard(vm, it) }
            item { AddCard { vm.open(Screen.AddDevice) } }
        }
    }
}

/** Показва се веднъж: предавателят трябва да сочи към уреда, а не към човека. */
@Composable
private fun AimHint(vm: MainViewModel) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
    fun seen() = vm.settings { it.copy(welcomeSeen = true) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AimPicture(Modifier.width(88.dp)); Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text("Насочи предавателя", style = MaterialTheme.typography.titleMedium); Text("Обърни телефона с USB порта към уреда. Екранът се завърта сам.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.End) { TextButton({ vm.flip() }) { Text(if (vm.flipped) "Върни екрана" else "Обърни сега") }; TextButton({ seen() }) { Text("Разбрах") } }
}

@Composable
private fun Empty(vm: MainViewModel) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.Center) {
        UpdateRow(vm, Modifier.padding(bottom = 24.dp))
        AimPicture(Modifier.fillMaxWidth(0.6f).align(Alignment.CenterHorizontally)); Spacer(Modifier.height(28.dp))
        Text("Едно дистанционно за всичко вкъщи", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(10.dp))
        Text("Насочи старото дистанционно към предавателя и натисни един бутон. „Лъч“ ще познае уреда и ще зареди останалите бутони.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Bottom {
        BeamButton("Познай старото дистанционно", Modifier.fillMaxWidth(), Icons.Rounded.SettingsRemote) { vm.open(Screen.Identify(null)) }
        QuietButton("Избери уред от списък", Modifier.fillMaxWidth(), Icons.Rounded.GridView) { vm.open(Screen.AddDevice) }
    }
}

@Composable
private fun Scenes(vm: MainViewModel, scenes: List<Scene>) = LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val shape = RoundedCornerShape(20.dp)
    items(scenes, key = { it.id }) { s ->
        val run = vm.runningScene?.takeIf { it.first == s.id }
        val fg = if (run != null) LocalLook.current.onBeam else MaterialTheme.colorScheme.onSurface
        Row(Modifier.clip(shape).background(if (run != null) LocalLook.current.beam else SolidColor(MaterialTheme.colorScheme.surfaceContainer)).clickable(role = Role.Button) { vm.runScene(s) }.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon((SCENE_ICONS[s.icon] ?: SCENE_ICONS.getValue("movie")).second, null, tint = if (run != null) fg else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column { Text(s.name, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1); if (run != null) Text("Стъпка ${run.second + 1} от ${s.steps.size}", style = MaterialTheme.typography.labelSmall, color = fg) }
            IconButton({ vm.open(Screen.SceneEdit(s.id)) }) { Icon(Icons.Rounded.Edit, "Промени сцена ${s.name}", Modifier.size(18.dp), tint = fg.copy(alpha = 0.7f)) }
        }
    }
    item {
        Row(Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button) { vm.open(Screen.SceneEdit(null)) }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(8.dp)); Text("Нова сцена", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Височината на картите расте с размера на шрифта: в нея има два реда за името и един под него. */
@Composable
private fun cardHeight() = with(LocalDensity.current) { 142.dp + 61.sp.toDp() }

@Composable
private fun AddCard(onClick: () -> Unit) { val c = MaterialTheme.colorScheme
    Column(Modifier.clip(RoundedCornerShape(26.dp)).border(1.5.dp, c.outlineVariant, RoundedCornerShape(26.dp)).clickable(role = Role.Button, onClick = onClick).height(cardHeight()), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(LocalLook.current.beam), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = LocalLook.current.onBeam) }
        Spacer(Modifier.height(10.dp)); Text("Добави уред", style = MaterialTheme.typography.titleSmall)
    } }

/** Картата е малко дистанционно: захранване и най-нужните „− / +“ са на една ръка разстояние. */
@Composable
private fun DeviceCard(vm: MainViewModel, d: SavedDevice) {
    val c = MaterialTheme.colorScheme; val look = LocalLook.current; val on = d.acTable != null && d.acState.power; val hue = look.hue(d.category); val shape = RoundedCornerShape(26.dp)
    Column(Modifier.clip(shape).background(c.surfaceContainer).background(Brush.linearGradient(listOf(hue.copy(alpha = if (look.dark) 0.16f else 0.12f), hue.copy(alpha = 0f)))).border(1.dp, edgeLight(), shape)
        .clickable(role = Role.Button) { vm.open(Screen.Remote(d.id)) }.height(cardHeight()).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
            CategoryBadge(d.category)
            Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) look.beam else SolidColor(c.surfaceContainerHighest)).irPress("Вкл/Изкл ${d.name}", false) { vm.power(d) }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PowerSettingsNew, null, tint = if (on) look.onBeam else c.onSurface) }
        }
        Spacer(Modifier.weight(1f))
        WholeText(d.name, MaterialTheme.typography.titleMedium, align = TextAlign.Start)
        Text(listOf(d.room, if (on) d.acState.mode.bg else d.brand).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { d.category.bg }, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        val pair = remember(d.buttons) { ROCKERS.firstOrNull { d.button(it.up) != null && d.button(it.down) != null } }
        when {
            d.acTable != null -> Mini("${d.acState.temp}°", "По-хладно", "По-топло", { vm.setAc(d, d.acState.copy(temp = d.acState.temp - 1)) }, { vm.setAc(d, d.acState.copy(temp = d.acState.temp + 1)) })
            pair != null -> { val dn = d.button(pair.down)!!; val up = d.button(pair.up)!!; Mini(pair.label, dn.label, up.label, { vm.press(dn.code, it) }, { vm.press(up.code, it) }) }
            else -> Box(Modifier.height(44.dp))
        }
    }
}

@Composable
private fun Mini(label: String, down: String, up: String, onDown: suspend (Boolean) -> Unit, onUp: suspend (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)), verticalAlignment = Alignment.CenterVertically) {
    RemoteKey(down, Modifier.size(44.dp), Icons.Rounded.Remove, CircleShape, hold = true, iconSize = 22.dp, plain = true, fire = onDown)
    WholeText(label, MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), lines = 1, least = 0.6f)
    RemoteKey(up, Modifier.size(44.dp), Icons.Rounded.Add, CircleShape, hold = true, iconSize = 22.dp, plain = true, fire = onUp)
}
