package bg.lach.remote.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.lach.core.*
import bg.lach.remote.BlasterState
import bg.lach.remote.MainViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalHaptics = staticCompositionLocalOf { true }
val LocalHold = staticCompositionLocalOf { true }

val Category.icon: ImageVector get() = when (this) {
    Category.TV -> Icons.Rounded.Tv; Category.AC -> Icons.Rounded.AcUnit; Category.STB -> Icons.Rounded.LiveTv; Category.PROJECTOR -> Icons.Rounded.Videocam
    Category.AUDIO -> Icons.Rounded.Speaker; Category.FAN -> Icons.Rounded.WindPower; Category.LED -> Icons.Rounded.Lightbulb; Category.DISC -> Icons.Rounded.Album
    Category.CAMERA -> Icons.Rounded.PhotoCamera; Category.VACUUM -> Icons.Rounded.CleaningServices; Category.HEATER -> Icons.Rounded.Fireplace; Category.AIR -> Icons.Rounded.Air
    Category.STREAMING -> Icons.Rounded.Cast; Category.DISPLAY -> Icons.Rounded.Monitor; Category.OTHER -> Icons.Rounded.SettingsRemote
}

val AcMode.icon: ImageVector get() = when (this) {
    AcMode.AUTO -> Icons.Rounded.AutoMode; AcMode.COOL -> Icons.Rounded.AcUnit; AcMode.HEAT -> Icons.Rounded.WbSunny; AcMode.DRY -> Icons.Rounded.WaterDrop; AcMode.FAN -> Icons.Rounded.WindPower
}

val Key.icon: ImageVector? get() = when (this) {
    Key.POWER, Key.POWER_ON, Key.POWER_OFF -> Icons.Rounded.PowerSettingsNew
    Key.VOL_UP -> Icons.AutoMirrored.Rounded.VolumeUp; Key.VOL_DOWN -> Icons.AutoMirrored.Rounded.VolumeDown; Key.MUTE -> Icons.AutoMirrored.Rounded.VolumeOff
    Key.UP -> Icons.Rounded.KeyboardArrowUp; Key.DOWN -> Icons.Rounded.KeyboardArrowDown; Key.LEFT -> Icons.AutoMirrored.Rounded.KeyboardArrowLeft; Key.RIGHT -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
    Key.CH_UP -> Icons.Rounded.KeyboardArrowUp; Key.CH_DOWN -> Icons.Rounded.KeyboardArrowDown
    Key.MENU -> Icons.Rounded.Menu; Key.BACK -> Icons.AutoMirrored.Rounded.ArrowBack; Key.EXIT -> Icons.Rounded.Close; Key.HOME -> Icons.Rounded.Home; Key.INFO -> Icons.Rounded.Info
    Key.GUIDE -> Icons.Rounded.CalendarViewDay; Key.SOURCE -> Icons.AutoMirrored.Rounded.Input; Key.TV -> Icons.Rounded.Tv; Key.LIST -> Icons.AutoMirrored.Rounded.List; Key.FAV -> Icons.Rounded.Star; Key.LAST -> Icons.Rounded.SwapHoriz
    Key.PLAY -> Icons.Rounded.PlayArrow; Key.PAUSE -> Icons.Rounded.Pause; Key.PLAY_PAUSE -> Icons.Rounded.PlayCircle; Key.STOP -> Icons.Rounded.Stop; Key.REC -> Icons.Rounded.FiberManualRecord
    Key.REW -> Icons.Rounded.FastRewind; Key.FF -> Icons.Rounded.FastForward; Key.PREV -> Icons.Rounded.SkipPrevious; Key.NEXT -> Icons.Rounded.SkipNext; Key.EJECT -> Icons.Rounded.Eject
    Key.SUBTITLE -> Icons.Rounded.Subtitles; Key.AUDIO -> Icons.Rounded.Translate; Key.TEXT -> Icons.Rounded.TextFields; Key.ASPECT -> Icons.Rounded.AspectRatio; Key.ZOOM -> Icons.Rounded.ZoomIn; Key.ZOOM_OUT -> Icons.Rounded.ZoomOut
    Key.PICTURE -> Icons.Rounded.Image; Key.SOUND, Key.MUSIC -> Icons.Rounded.MusicNote; Key.SLEEP -> Icons.Rounded.Bedtime; Key.TIMER -> Icons.Rounded.Timer; Key.SETTINGS -> Icons.Rounded.Settings; Key.APPS -> Icons.Rounded.Apps
    Key.INTERNET -> Icons.Rounded.Language; Key.BLUETOOTH -> Icons.Rounded.Bluetooth; Key.USB -> Icons.Rounded.Usb; Key.RADIO -> Icons.Rounded.Radio; Key.REPEAT -> Icons.Rounded.Repeat; Key.SHUFFLE -> Icons.Rounded.Shuffle
    Key.SPEED, Key.SPEED_UP, Key.SPEED_DOWN, Key.NATURAL -> Icons.Rounded.WindPower; Key.SWING -> Icons.Rounded.SyncAlt; Key.COOL -> Icons.Rounded.AcUnit; Key.HEAT -> Icons.Rounded.WbSunny; Key.DRY, Key.HUMIDITY -> Icons.Rounded.WaterDrop
    Key.AUTO -> Icons.Rounded.AutoMode; Key.TURBO -> Icons.Rounded.Bolt; Key.ECO -> Icons.Rounded.Eco; Key.LIGHT -> Icons.Rounded.Lightbulb; Key.BRIGHT_UP -> Icons.Rounded.BrightnessHigh; Key.BRIGHT_DOWN -> Icons.Rounded.BrightnessLow
    Key.PHOTO -> Icons.Rounded.PhotoCamera; Key.VIDEO_REC -> Icons.Rounded.Videocam; Key.FREEZE -> Icons.Rounded.PauseCircle; Key.BLANK -> Icons.Rounded.VisibilityOff; Key.DOCK -> Icons.Rounded.Dock; Key.CLEAN -> Icons.Rounded.CleaningServices
    Key.LOCK -> Icons.Rounded.Lock; Key.PIP -> Icons.Rounded.PictureInPicture; Key.GAME -> Icons.Rounded.SportsEsports; Key.HELP -> Icons.AutoMirrored.Rounded.Help; Key.FLAME -> Icons.Rounded.LocalFireDepartment; Key.TOP_MENU, Key.DVD, Key.CD -> Icons.Rounded.Album
    else -> null
}

/** Истинският цвят на бутони за цвят и LED ленти. */
val Key.swatch: Color? get() = when (this) {
    Key.RED -> Color(0xFFE5484D); Key.GREEN -> Color(0xFF30A46C); Key.YELLOW -> Color(0xFFF5C518); Key.BLUE -> Color(0xFF3B82F6); Key.WHITE -> Color(0xFFF5F5F0); Key.WARM -> Color(0xFFFFC98A); Key.COLD_LIGHT -> Color(0xFFCFE6FF)
    Key.ORANGE -> Color(0xFFF5803E); Key.PURPLE -> Color(0xFF8E4EC6); Key.PINK -> Color(0xFFE93D82); Key.CYAN -> Color(0xFF12A5C0); else -> null
}

/** Бутони, които има смисъл да се повтарят при задържане. */
val Key.holds: Boolean get() = this in HOLD
private val HOLD = setOf(Key.VOL_UP, Key.VOL_DOWN, Key.CH_UP, Key.CH_DOWN, Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.TEMP_UP, Key.TEMP_DOWN, Key.BRIGHT_UP, Key.BRIGHT_DOWN, Key.SPEED_UP, Key.SPEED_DOWN,
    Key.BASS_UP, Key.BASS_DOWN, Key.TREBLE_UP, Key.TREBLE_DOWN, Key.REW, Key.FF, Key.ZOOM, Key.ZOOM_OUT, Key.KEYSTONE_UP, Key.KEYSTONE_DOWN, Key.FOCUS_UP, Key.FOCUS_DOWN)

/**
 * Натискане като на истинско дистанционно: праща почти веднага, а при задържане повтаря.
 * Кратката пауза пази от случайно излъчване при превъртане на екрана.
 */
fun Modifier.irPress(label: String, hold: Boolean, onState: (Boolean) -> Unit = {}, fire: suspend (fresh: Boolean) -> Unit): Modifier = composed {
    val scope = rememberCoroutineScope(); val view = LocalView.current; val haptics = LocalHaptics.current; val mayHold = hold && LocalHold.current
    val current by rememberUpdatedState(fire); val state by rememberUpdatedState(onState)
    fun buzz() { if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    this.semantics(mergeDescendants = true) { role = Role.Button; contentDescription = label; onClick { scope.launch { current(true) }; true } }
        .pointerInput(mayHold) {
            awaitEachGesture {
                awaitFirstDown()
                state(true)
                var fired = false
                val job: Job = scope.launch {
                    delay(60); fired = true; buzz()
                    // Първото натискане е отделно: пускането на пръста спира само повторенията, не и него.
                    val first = scope.launch { current(true) }
                    if (mayHold) { delay(340); first.join(); while (true) { current(false); delay(30) } }
                }
                val up = waitForUpOrCancellation()
                state(false)
                job.cancel()
                if (up != null && !fired) { buzz(); scope.launch { current(true) } }
            }
        }
}

/** Тънка светлина по горния ръб: плочките изглеждат като истински бутони. */
@Composable
fun edgeLight(bright: Boolean = false): Brush = if (LocalLook.current.dark || bright) Brush.verticalGradient(listOf(Color.White.copy(alpha = if (bright) 0.35f else 0.10f), Color.White.copy(alpha = 0.02f)))
    else Brush.verticalGradient(listOf(Color.White, Color.Black.copy(alpha = 0.06f)))

/** Икона на вид уред върху плочка в неговия цвят. */
@Composable
fun CategoryBadge(c: Category, size: Dp = 44.dp) { val h = LocalLook.current.hue(c)
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(h.copy(alpha = 0.17f)), contentAlignment = Alignment.Center) { Icon(c.icon, null, Modifier.size(size * 0.58f), tint = h) } }

/** Превключвател с няколко положения. */
@Composable
fun Segments(all: List<String>, at: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) = Row(modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp)) {
    all.forEachIndexed { i, t -> val on = i == at; val c = MaterialTheme.colorScheme
        val bg by animateColorAsState(if (on) c.surfaceContainerHighest else c.surfaceContainerHighest.copy(alpha = 0f), label = "segment")
        Box(Modifier.weight(1f).clip(CircleShape).background(bg).selectable(on, role = Role.Tab) { onPick(i) }.heightIn(min = 44.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            WholeText(t, MaterialTheme.typography.labelLarge, if (on) c.onSurface else c.onSurfaceVariant, lines = 1, least = 0.6f) } }
}

/** Намалява шрифта, докато никоя дума не остане разкъсана на два реда и целият надпис се събере. */
private data class WholeWords(val from: Float, val to: Float) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        var s = from
        while (s > to) {
            val r = performLayout(constraints, text, s.sp)
            val broken = (0 until r.lineCount - 1).any { i -> val e = r.getLineEnd(i); e in 1 until text.length && text[e - 1].isLetterOrDigit() && text[e].isLetterOrDigit() }
            if (!broken && !r.hasVisualOverflow && !r.isLineEllipsized(r.lineCount - 1)) return s.sp
            s -= 0.5f
        }
        return to.sp
    }
}

/** Надпис на тясно място: първо ползва всички редове, после по-дребен шрифт и чак накрая многоточие. */
@Composable
fun WholeText(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier, lines: Int = 2, least: Float = 0.72f, align: TextAlign = TextAlign.Center) =
    Text(text, modifier, color, WholeWords(style.fontSize.value, style.fontSize.value * least), style = style, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** Плочка-бутон на дистанционно. */
@Composable
fun RemoteKey(
    label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, shape: Shape = RoundedCornerShape(20.dp), brush: Brush? = null, tint: Color? = null,
    showLabel: Boolean = icon == null, hold: Boolean = false, iconSize: Dp = 26.dp, plain: Boolean = false, fire: suspend (Boolean) -> Unit,
) {
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (down) 0.94f else 1f, tween(90), label = "press")
    val c = MaterialTheme.colorScheme
    val fg = tint ?: if (brush != null) LocalLook.current.onBeam else c.onSurface
    Column(
        modifier.scale(s).clip(shape).background(brush ?: SolidColor(if (down) c.surfaceContainerHighest else if (plain) Color.Transparent else c.surfaceContainerHigh))
            .then(if (plain) Modifier else Modifier.border(1.dp, edgeLight(brush != null), shape)).irPress(label, hold, { down = it }, fire).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(iconSize), tint = fg)
        if (showLabel) WholeText(label, if (icon != null) MaterialTheme.typography.labelSmall else if (label.length <= 3 && brush !is SolidColor) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium, fg, least = 0.6f)
    }
}

private class Face(val short: String, val long: String, val color: Color, val act: String? = null)

@Composable
private fun face(s: BlasterState): Face { val look = LocalLook.current; return when (s) {
    BlasterState.Unplugged -> Face("Включи предавателя", "Включи предавателя в USB порта", MaterialTheme.colorScheme.onSurfaceVariant)
    BlasterState.NeedsPermission -> Face("Разреши достъп", "Предавателят чака разрешение", look.accent.b, "Разреши")
    BlasterState.Connecting -> Face("Свързване…", "Свързване с предавателя…", look.accent.b)
    is BlasterState.Ready -> Face("Готов", "Предавателят е готов", look.ok)
    is BlasterState.Failed -> Face("Опитай пак", s.reason, look.danger, "Опитай пак")
} }

/** Точка, която проблясва при всяко излъчване. */
@Composable
private fun Spark(beam: Int, color: Color) {
    val glow = remember { Animatable(0f) }
    LaunchedEffect(beam) { if (beam > 0) { glow.snapTo(1f); glow.animateTo(0f, tween(500)) } }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(16.dp)) {
        Box(Modifier.size((8 + 8 * glow.value).dp).clip(CircleShape).background(color.copy(alpha = 0.35f)))
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    }
}

/** Състоянието на предавателя като плочка: само където има място за нея. */
@Composable
fun BlasterPill(vm: MainViewModel, modifier: Modifier = Modifier) {
    val st by vm.blaster.state.collectAsState(); val f = face(st); val c = MaterialTheme.colorScheme
    Row(
        modifier.clip(CircleShape).background(c.surfaceContainerHigh).then(if (f.act != null) Modifier.clickable(role = Role.Button) { vm.blaster.connect() } else Modifier).heightIn(min = 40.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spark(vm.beam, f.color)
        Text(f.short, style = MaterialTheme.typography.labelLarge, color = if (f.act != null) c.onSurface else c.onSurfaceVariant, maxLines = 1)
    }
}

/**
 * Горе вдясно, откъдето се излъчва: готовият предавател и бутонът за обръщане.
 * Когато предавателят не е готов, тук няма нищо, а обяснението е на свой ред отдолу ([BlasterStrip]), за да остава място за заглавието.
 */
@Composable
fun Status(vm: MainViewModel, pill: Boolean = false) {
    val st by vm.blaster.state.collectAsState(); val f = face(st)
    if (st is BlasterState.Ready) { if (pill) BlasterPill(vm) else Box(Modifier.size(24.dp, 48.dp).semantics { contentDescription = f.long }, contentAlignment = Alignment.Center) { Spark(vm.beam, f.color) } }
    FlipButton(vm)
}

/** Ред под заглавието, докато предавателят не е готов: казва какво липсва и дава бутон, ако има какво да се натисне. */
@Composable
fun BlasterStrip(vm: MainViewModel) {
    val st by vm.blaster.state.collectAsState(); val c = MaterialTheme.colorScheme
    // последният текст остава, докато редът се прибира
    var last by remember { mutableStateOf(st) }; if (st !is BlasterState.Ready) last = st
    AnimatedVisibility(st !is BlasterState.Ready) { val f = face(last)
        Row(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 4.dp, bottom = 8.dp).clip(RoundedCornerShape(18.dp)).background(c.surfaceContainerHigh).then(if (f.act != null) Modifier.clickable(role = Role.Button) { vm.blaster.connect() } else Modifier)
            .heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spark(vm.beam, f.color)
            Text(f.long, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (f.act != null) c.onSurface else c.onSurfaceVariant)
            f.act?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = c.primary) }
        }
    }
}

/** Обръща екрана, за да сочи предавателят към уреда. */
@Composable
fun FlipButton(vm: MainViewModel) = IconButton({ vm.flip() }) {
    val turn by animateFloatAsState(if (vm.flipped) 180f else 0f, tween(260), label = "flip")
    Icon(Icons.Rounded.ScreenRotationAlt, if (vm.flipped) "Върни екрана в обикновено положение" else "Обърни екрана с предавателя напред", Modifier.rotate(turn), tint = if (vm.flipped) MaterialTheme.colorScheme.primary else LocalContentColor.current)
}

/** Горен панел. С [vm] показва и състоянието на предавателя; заглавието винаги има предимство пред всичко друго. */
@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)?, vm: MainViewModel? = null, strip: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().topSafe().padding(start = if (onBack != null) 8.dp else 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp, end = 4.dp)) {
            WholeText(title, MaterialTheme.typography.titleLarge, align = TextAlign.Start)
            if (!subtitle.isNullOrBlank()) WholeText(subtitle, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant, lines = 1, align = TextAlign.Start)
        }
        if (vm != null) Status(vm)
        actions()
    }
    if (vm != null && strip) BlasterStrip(vm)
}

/** Главният бутон на екрана. */
@Composable
fun BeamButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val look = LocalLook.current; val c = MaterialTheme.colorScheme
    val fg = if (enabled) look.onBeam else c.onSurfaceVariant
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(if (enabled) look.beam else SolidColor(c.surfaceContainerHigh)).clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = fg); Spacer(Modifier.width(10.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.onSurface, enabled: Boolean = true, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        val fg = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        if (icon != null) { Icon(icon, null, tint = fg); Spacer(Modifier.width(10.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
    }
}

/** Ред в списък: икона, два реда текст и стрелка. */
@Composable
fun RowItem(title: String, subtitle: String? = null, icon: ImageVector? = null, highlight: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surfaceContainer).then(if (highlight) Modifier.background(LocalLook.current.accent.a.copy(alpha = 0.10f)).border(1.5.dp, LocalLook.current.beam, RoundedCornerShape(20.dp)) else Modifier).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = c.primary); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() } else if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.onSurfaceVariant)
    }
}

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Field(value: String, label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onChange: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    OutlinedTextField(value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(18.dp), leadingIcon = icon?.let { { Icon(it, null) } },
        trailingIcon = if (value.isNotEmpty()) ({ IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Изчисти") } }) else null,
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = c.surfaceContainer, focusedContainerColor = c.surfaceContainer, unfocusedBorderColor = c.outlineVariant, focusedBorderColor = c.primary))
}

val ROOMS = listOf("Хол", "Спалня", "Кухня", "Детска", "Кабинет", "Офис")

/** Име и стая при запазване на уред. */
@Composable
fun NameAndRoom(name: String, room: String, known: List<String>, onName: (String) -> Unit, onRoom: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(name, "Име на уреда", onChange = onName)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in (known + ROOMS).distinct()) FilterChip(room == r, { onRoom(if (room == r) "" else r) }, { Text(r) }, shape = CircleShape)
        }
    }
}

@Composable
fun Bottom(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** Съдържание по средата на екрана, което се превърта, ако екранът е нисък или шрифтът е голям. */
@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally, content)

/** Логото: от картината за иконата се вижда средната част, както я изрязва и телефонът. */
@Composable
fun Logo(size: Dp, modifier: Modifier = Modifier) = Image(painterResource(bg.lach.remote.R.mipmap.ic_launcher_art), null, modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).scale(1.5f))

@Composable
fun Waiting(text: String) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { CircularProgressIndicator(); Spacer(Modifier.height(16.dp)); Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }

val Edge: Dp = 16.dp
