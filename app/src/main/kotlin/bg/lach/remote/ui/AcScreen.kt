package bg.lach.remote.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import bg.lach.core.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun AcMode.colors(look: Look): Pair<Color, Color> = when (this) {
    AcMode.COOL -> Color(0xFF3C9BFF) to Color(0xFF7FE3FF); AcMode.HEAT -> Color(0xFFFF6B4A) to Color(0xFFFFB03A); AcMode.DRY -> Color(0xFF19C8B9) to Color(0xFF8DE8C5)
    AcMode.FAN -> Color(0xFF8FA0B5) to Color(0xFFC8D3E0); AcMode.AUTO -> look.accent.a to look.accent.b
}

@Composable
fun AcPad(t: AcTable, s: AcState, onChange: (AcState) -> Unit, onExtra: (String) -> Unit) {
    val look = LocalLook.current; val c = MaterialTheme.colorScheme; val col = s.mode.colors(look)
    fun set(x: AcState) { val f = t.fit(x); if (f != s) onChange(f) }
    val fans = remember(t, s.mode) { t.fansFor(s.mode) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).bottomSafe().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Dial(t, s, col) { set(s.copy(temp = it)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            RemoteKey("По-хладно", Modifier.size(76.dp), Icons.Rounded.Remove, CircleShape, hold = true, iconSize = 32.dp) { set(s.copy(temp = s.temp - 1)) }
            RemoteKey(if (s.power) "Изключи" else "Включи", Modifier.size(96.dp), Icons.Rounded.PowerSettingsNew, CircleShape, iconSize = 40.dp, brush = if (s.power) Brush.linearGradient(listOf(col.first, col.second)) else null) { onChange(s.copy(power = !s.power)) }
            RemoteKey("По-топло", Modifier.size(76.dp), Icons.Rounded.Add, CircleShape, hold = true, iconSize = 32.dp) { set(s.copy(temp = s.temp + 1)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in t.modes) { val on = m == s.mode; val mc = m.colors(look)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (on) SolidColor(mc.first.copy(alpha = 0.22f)) else SolidColor(c.surfaceContainer)).clickable(role = Role.RadioButton) { set(s.copy(mode = m)) }
                    .semantics { selected = on; contentDescription = m.bg }.heightIn(min = 72.dp).padding(horizontal = 2.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(m.icon, null, tint = if (on) (if (look.dark) mc.second else c.onSurface) else c.onSurfaceVariant); Spacer(Modifier.height(4.dp)); Text(SHORT.getValue(m), style = MaterialTheme.typography.labelSmall, color = if (on) c.onSurface else c.onSurfaceVariant, maxLines = 1)
                } }
        }
        if (fans.size > 1) Options("Вентилатор", fans, s.fan, ::fanLabel) { set(s.copy(fan = it)) }
        if (t.swings.size > 1) Options("Въздушна струя", t.swings, s.swing, ::swingLabel) { set(s.copy(swing = it)) }
        val ex = t.extras.filter { it != "off" && it != "on" }
        if (ex.isNotEmpty()) { Section("Още функции", Modifier.fillMaxWidth()); FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (e in ex) AssistChip({ onExtra(e) }, { Text(extraLabel(e)) }, shape = CircleShape) } }
    }
}

private val SHORT = mapOf(AcMode.AUTO to "Авто", AcMode.COOL to "Студ", AcMode.HEAT to "Топло", AcMode.DRY to "Сухо", AcMode.FAN to "Вятър")

@Composable
private fun Options(title: String, all: List<String>, now: String, label: (String) -> String, pick: (String) -> Unit) {
    Section(title, Modifier.fillMaxWidth())
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in all) FilterChip(x == now, { pick(x) }, { Text(label(x)) }, shape = CircleShape) }
}

/** Кръгова скала: влачи се с пръст или се ползват бутоните под нея. */
@Composable
private fun Dial(t: AcTable, s: AcState, col: Pair<Color, Color>, onTemp: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme; val span = (t.maxTemp - t.minTemp).coerceAtLeast(1)
    var drag by remember { mutableStateOf<Int?>(null) }
    val shown = drag ?: s.temp; val now by rememberUpdatedState(onTemp)
    val part by animateFloatAsState((shown - t.minTemp).toFloat() / span, label = "temp")
    val alpha = if (s.power) 1f else 0.45f; val track = c.surfaceContainerHigh; val knob = c.background
    Box(Modifier.size(272.dp).semantics { contentDescription = "$shown градуса" }.pointerInput(t) {
        fun at(p: Offset): Int { val deg = (atan2(p.y - size.height / 2f, p.x - size.width / 2f) * 180 / PI + 360) % 360; val a = ((deg - 135 + 360) % 360).let { if (it > 315) 0.0 else it.coerceAtMost(270.0) }; return t.minTemp + (a / 270 * span).roundToInt() }
        // Влаченето започва само от пръстена, за да може екранът да се превърта от средата.
        detectDragGestures(onDragStart = { p -> if ((p - Offset(size.width / 2f, size.height / 2f)).getDistance() > size.width * 0.33f) drag = at(p) }, onDragEnd = { drag?.let { now(it) }; drag = null }, onDragCancel = { drag = null }) { ch, _ -> if (drag != null) { ch.consume(); drag = at(ch.position) } }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(18.dp)) {
            val st = Stroke(22.dp.toPx(), cap = StrokeCap.Round); val r = size.minDimension / 2
            drawArc(track, 135f, 270f, false, style = st)
            drawArc(Brush.linearGradient(listOf(col.first.copy(alpha = alpha), col.second.copy(alpha = alpha))), 135f, (270f * part).coerceAtLeast(0.1f), false, style = st)
            val a = (135 + 270 * part) * PI / 180; val p = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
            drawCircle(col.second.copy(alpha = alpha).compositeWith(track), 16.dp.toPx(), p); drawCircle(knob, 7.dp.toPx(), p)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (s.power) s.mode.bg else "Изключен", style = MaterialTheme.typography.titleSmall, color = c.onSurfaceVariant)
            Text("$shown°", style = MaterialTheme.typography.displayLarge, color = if (s.power) c.onBackground else c.onSurfaceVariant)
            Text("${t.minTemp}–${t.maxTemp}°", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

private fun Color.compositeWith(b: Color) = Color(red * alpha + b.red * (1 - alpha), green * alpha + b.green * (1 - alpha), blue * alpha + b.blue * (1 - alpha))
