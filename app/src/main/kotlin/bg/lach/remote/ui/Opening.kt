package bg.lach.remote.ui

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import bg.lach.core.OpenStyle
import bg.lach.remote.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Анимациите при отваряне. Рисуват се със слоеве от самото лого (tools/logo/layers.py):
 * изгасена плочка и пръстен, а върху тях се ДОБАВЯ светлината: лъч, странични вълни и сияние по ръба.
 * Когато всичко свети докрай, сборът е точно оригиналната картинка.
 *
 * Мерните единици тук са точките на платното 1024 × 1024; плочката е 232 dp, както в началния екран на Android.
 */
internal class Light(val image: ImageBitmap, val x: Float, val y: Float)
internal class LogoArt(val tile: ImageBitmap, val beam: Light, val waves: Light, val edge: Light)

/** Разчетените слоеве се помнят, докато има памет: при избор в Настройки анимациите се сменят веднага. */
@Volatile private var kept: SoftReference<LogoArt>? = null

internal fun loadLogo(r: Resources): LogoArt = kept?.get() ?: read(r).also { kept = SoftReference(it) }

private fun read(r: Resources): LogoArt {
    fun img(@DrawableRes id: Int) = ImageBitmap.imageResource(r, id)
    // отместванията ги печата layers.py
    return LogoArt(img(R.drawable.logo_tile), Light(img(R.drawable.logo_beam), 119f, 104f), Light(img(R.drawable.logo_waves), 105f, 227f), Light(img(R.drawable.logo_edge), 57f, 52f))
}

private const val RING_X = 355f
private const val RING_Y = 665f
private val CANVAS_DP = 232.dp * (1840f / 1518f)
private val LENS = Offset(511.4f, 758.5f)      // откъдето излиза лъчът
private val WAVES = Offset(511.7f, 532f)       // центърът на страничните вълни
private val MIDDLE = Offset(512f, 512f)

private val Start = Color(0xFF181E27)          // същият като @color/start
private val Warm = Color(0xFFFF5A45)
private val Hot = Color(0xFFFFD9A0)

/** Колко трае всяка анимация. „Неон“ е по-дълга заради плавното влизане; другите са под 2 секунди. */
internal val OpenStyle.millis: Int get() = when (this) { OpenStyle.SHOT -> 1550; OpenStyle.SONAR -> 1750; OpenStyle.NEON -> 2750; OpenStyle.BUILD -> 1850; OpenStyle.DIVE -> 1500; else -> 0 }

/** Покрива екрана, изиграва [style] по часовника [t] и вика [onDone]. Докосване или „назад“ я прескача. */
@Composable
fun Opening(style: OpenStyle, t: Animatable<Float, AnimationVector1D>, onDone: () -> Unit) {
    val res = LocalContext.current.resources
    val done by rememberUpdatedState(onDone)
    val ring = remember { ImageBitmap.imageResource(res, R.drawable.logo_ring) }
    val art by produceState(kept?.get()) { if (value == null) value = withContext(Dispatchers.Default) { loadLogo(res) } }
    val fade = remember(style) { Animatable(1f) }
    var skip by remember(style) { mutableStateOf(false) }

    LaunchedEffect(style, art != null) {
        if (art == null) return@LaunchedEffect
        withFrameNanos { }; withFrameNanos { } // първият кадър построява целия екран отдолу и е по-бавен
        t.animateTo(style.millis.toFloat(), tween(style.millis, easing = LinearEasing)); done()
    }
    LaunchedEffect(skip) { if (skip) { fade.animateTo(0f, tween(140)); done() } }
    BackHandler { skip = true }
    val top = WindowInsets.systemBars.union(WindowInsets.displayCutout).getTop(LocalDensity.current)

    Canvas(
        Modifier.fillMaxSize().clearAndSetSemantics { }
            .pointerInput(style) { awaitEachGesture { awaitFirstDown().consume(); skip = true; do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }) } }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = fade.value },
    ) { openingFrame(style, art, ring, t.value, top) }
}

/** Един кадър в момента [t] (ms). Платното трябва да е отделен слой, защото накрая се изтрива и отдолу остава приложението. */
internal fun DrawScope.openingFrame(style: OpenStyle, art: LogoArt?, ring: ImageBitmap, t: Float, top: Int = 0) {
    val s = Stage(this, art, ring, t, top)
    when (style) {
        OpenStyle.SONAR -> s.sonar(); OpenStyle.NEON -> s.neon(); OpenStyle.BUILD -> s.build(); OpenStyle.DIVE -> s.dive()
        else -> s.shot()
    }
}

private val OutBack = CubicBezierEasing(0.34f, 1.45f, 0.64f, 1f)
private val InOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private val Out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val In = CubicBezierEasing(0.55f, 0f, 0.9f, 0.45f)

/** Равномерно забързване и забавяне, без рязко начало или край. */
private val Soft = CubicBezierEasing(0.40f, 0f, 0.50f, 1f)
/** Неонът запалва с меки примигвания: (ms, яркост). */
private val FLICK = listOf(0f to 0f, 45f to 0.75f, 95f to 0.15f, 150f to 0.70f, 215f to 0.30f, 300f to 0.95f, 350f to 0.70f, 440f to 1f)

/** Докъде е „пристигнало“ приложението отдолу: 0 = леко отдалечено, 1 = на мястото си. */
internal fun OpenStyle.arrival(t: Float): Float = if (this == OpenStyle.NEON) Soft.transform(((t - 1750f) / 1000f).coerceIn(0f, 1f)) else 1f

/** Докога лентите на телефона са като за тъмен екран. При „Неон“ се сменят насред прелива, за да не подскочат накрая. */
internal fun OpenStyle.dark(t: Float): Boolean = t < if (this == OpenStyle.NEON) 2300 else millis

private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

/** Инструментите за рисуване на един кадър. */
private class Stage(val d: DrawScope, val art: LogoArt?, val ring: ImageBitmap, val t: Float, val top: Int) {
    val u = with(d) { CANVAS_DP.toPx() } / 1024f
    val mid = d.center
    /** От точка на логото към точка на екрана. */
    fun at(p: Offset) = mid + (p - MIDDLE) * u

    fun k(from: Int, to: Int, e: Easing = LinearEasing) = e.transform(((t - from) / (to - from)).coerceIn(0f, 1f))
    /** 0 → 1 → 0 */
    fun bump(from: Int, to: Int) = sin(k(from, to) * Math.PI.toFloat())

    // ---------------------------------------------------------------- слоеве

    fun back(alpha: Float, cover: Float = 1f) = with(d) {
        if (cover >= 1f) drawRect(Start)
        val r = Offset(570f, 570f) * u
        if (alpha > 0f) drawRect(Brush.linearGradient(listOf(Color(0xFF262F38), Color(0xFF1A2129), Color(0xFF0D1117)), mid - r, mid + r), alpha = alpha * cover)
    }

    /** Всичко в [body] е в единиците на логото. */
    inline fun logo(scale: Float = 1f, pivot: Offset = MIDDLE, move: Offset = Offset.Zero, body: DrawScope.() -> Unit) = d.withTransform({
        translate(mid.x - MIDDLE.x * u + move.x, mid.y - MIDDLE.y * u + move.y); scale(u, u, Offset.Zero); scale(scale, scale, pivot)
    }) { body() }

    fun DrawScope.tile(alpha: Float) { art?.let { if (alpha > 0f) drawImage(it.tile, alpha = alpha.coerceAtMost(1f)) } }
    fun DrawScope.ring(dy: Float = 0f) = drawImage(ring, Offset(RING_X, RING_Y + dy))

    /** Добавя светлина със сила [gain]. */
    fun DrawScope.add(l: Light, gain: Float) {
        var g = gain
        while (g > 0.004f) { drawImage(l.image, Offset(l.x, l.y), alpha = g.coerceAtMost(1f), blendMode = BlendMode.Plus); g -= 1f }
    }

    /** Същото, но [mask] показва само част от светлината. Всички [lights] минават през един слой, за да е леко и за слаб телефон. */
    fun DrawScope.add(lights: List<Light>, gain: Float, mask: Brush, shift: Offset = Offset.Zero) {
        if (gain <= 0.004f) return
        val box = Rect(lights.minOf { it.x }, lights.minOf { it.y }, lights.maxOf { it.x + it.image.width }, lights.maxOf { it.y + it.image.height })
        withTransform({ translate(shift.x, shift.y) }) {
            drawIntoCanvas { c ->
                c.saveLayer(box, Paint().apply { blendMode = BlendMode.Plus; alpha = gain.coerceAtMost(1f) })
                for (l in lights) drawImage(l.image, Offset(l.x, l.y), blendMode = BlendMode.Plus)
                drawRect(mask, box.topLeft, box.size, blendMode = BlendMode.DstIn)
                c.restore()
            }
        }
    }
    fun DrawScope.add(l: Light, gain: Float, mask: Brush, shift: Offset = Offset.Zero) = add(listOf(l), gain, mask, shift)

    /** Свети само вътре в радиус [r] около [c]. */
    fun within(c: Offset, r: Float, soft: Float = 90f): Brush { val e = r + soft; return Brush.radialGradient(0f to Color.White, (r / e).coerceIn(0f, 0.999f) to Color.White, 1f to Color.Transparent, center = c, radius = e.coerceAtLeast(1f)) }
    /** Свети само в пояса около радиус [r]: пробягващ импулс. */
    fun band(c: Offset, r: Float, w: Float = 90f): Brush { val e = r + w; return Brush.radialGradient(0f to Color.Transparent, ((r - w) / e).coerceIn(0f, 0.998f) to Color.Transparent, (r / e).coerceIn(0.001f, 0.999f) to Color.White, 1f to Color.Transparent, center = c, radius = e.coerceAtLeast(1f)) }

    fun DrawScope.glow(c: Offset, r: Float, a: Float, hot: Boolean = true) {
        if (a > 0.004f && r > 1f) drawCircle(Brush.radialGradient(listOf((if (hot) Hot else Warm).copy(alpha = 0.8f * a.coerceAtMost(1f)), Warm.copy(alpha = 0.32f * a.coerceAtMost(1f)), Color.Transparent), c, r), r, c, blendMode = BlendMode.Plus)
    }

    /** Приложението се открива през растящ кръг с нажежен ръб. */
    fun open(p: Float, c: Offset = at(LENS), rings: Int = 1) = with(d) {
        if (p <= 0f) return@with
        val far = hypot(maxOf(c.x, size.width - c.x), maxOf(c.y, size.height - c.y)); val soft = 70.dp.toPx(); val r = p * (far + soft)
        val a = (1f - p * p).coerceIn(0f, 1f)
        for (i in rings - 1 downTo 0) { val q = r + i * 46.dp.toPx() * (0.4f + p); drawCircle(Warm.copy(alpha = a * (if (i == 0) 0.9f else 0.35f / i)), q, c, style = Stroke((if (i == 0) 26 else 6).dp.toPx() * (1f - 0.6f * p)), blendMode = BlendMode.Plus) }
        drawCircle(Hot.copy(alpha = a), r, c, style = Stroke(5.dp.toPx()), blendMode = BlendMode.Plus)
        drawCircle(Brush.radialGradient(0f to Color.Black, ((r - soft * 0.35f) / r).coerceIn(0f, 0.999f) to Color.Black, 1f to Color.Transparent, center = c, radius = r.coerceAtLeast(1f)), r, c, blendMode = BlendMode.DstOut)
    }

    /** Целият кадър избледнява и отдолу остава приложението. */
    fun vanish(p: Float) = with(d) { if (p > 0f) drawRect(Color.Black.copy(alpha = p.coerceAtMost(1f)), blendMode = BlendMode.DstOut) }

    // ---------------------------------------------------------------- вариантите

    /** Лещата се запалва, лъчът изстрелва нагоре, вълните се разлитат и приложението се отваря от лещата. */
    fun shot() {
        back(k(0, 260))
        val out = k(1080, 1550, InOut)
        logo(1f + 0.05f * out, LENS) {
            tile(k(40, 340, Out)); ring()
            val a = art ?: return@logo
            val lens = k(120, 300, Out); val beam = k(270, 640, Out)
            if (beam >= 1f) add(a.beam, 1f) else add(a.beam, minOf(1f, lens * 1.2f), within(LENS, mix(26f * lens, 760f, beam), mix(46f, 170f, beam)))
            add(a.beam, 0.9f * bump(280, 700), band(LENS, 760f * k(280, 700, LinearOutSlowInEasing), 120f))
            glow(LENS, mix(80f, 330f, bump(160, 620)), 0.9f * bump(140, 640))
            val w = k(470, 860, Out); if (w >= 1f) add(a.waves, 1f) else add(a.waves, minOf(1f, w * 1.6f), within(WAVES, mix(90f, 430f, w), 60f))
            add(a.edge, k(680, 900, Out) + 0.8f * bump(700, 1080))
            add(a.beam, 0.55f * bump(800, 1180), band(LENS, 700f * k(800, 1180), 110f))
            add(a.waves, 0.5f * bump(860, 1200), band(WAVES, mix(120f, 480f, k(860, 1200)), 80f))
        }
        open(out)
    }

    /** Три импулса тръгват от лещата; всеки оставя логото по-светло, а последният открива приложението. */
    fun sonar() {
        back(k(0, 260))
        val out = k(1230, 1750, InOut); val steps = floatArrayOf(0f, 0.22f, 0.55f, 1f); val starts = intArrayOf(120, 460, 800)
        logo {
            tile(k(30, 380, Out)); ring()
            val a = art ?: return@logo
            val lights = listOf(a.beam, a.waves, a.edge); val past = steps[starts.count { t >= it + 560 }]
            for (l in lights) add(l, past) // оставеното от вече отминалите импулси
            for (i in 0..2) {
                val p = k(starts[i], starts[i] + 560, LinearOutSlowInEasing); if (p <= 0f) break
                val r = 980f * p
                if (p < 1f) { add(lights, steps[i + 1] - steps[i], within(LENS, r, 110f)); add(lights, 0.9f * (1f - p), band(LENS, r, 80f)) }
                glow(LENS, 170f, 0.9f * bump(starts[i] - 40, starts[i] + 300))
                if (p < 1f) drawCircle(Warm.copy(alpha = 0.55f * (1f - p)), r, LENS, style = Stroke(mix(7f, 2f, p)), blendMode = BlendMode.Plus)
            }
        }
        open(out, rings = 3)
    }

    /**
     * Светва като неонова табела: ръбът, вълните, лъчът. Постоява, после логото се разтваря в меко сияние,
     * а приложението изплува бавно под него (виж [arrival]).
     */
    fun neon() {
        fun flick(from: Int): Float {
            val x = t - from; if (x <= 0f) return 0f
            for (i in 1 until FLICK.size) if (x < FLICK[i].first) { val (x0, y0) = FLICK[i - 1]; val (x1, y1) = FLICK[i]; return mix(y0, y1, (x - x0) / (x1 - x0)) }
            return 1f
        }
        back(k(0, 300))
        val melt = k(1600, 2300, Soft); val leave = k(1600, 2750, Soft)
        logo(1f + 0.10f * leave) {
            tile(k(0, 320, Out)); ring()
            val a = art ?: return@logo
            val hum = 1f + 0.04f * sin(t / 60f) + 0.35f * bump(1080, 1900)
            add(a.edge, flick(150) * hum)
            if (t >= 900) add(a.waves, hum) else {
                add(a.waves, flick(370), Brush.horizontalGradient(0.499f to Color.White, 0.501f to Color.Transparent, startX = 0f, endX = 1024f))
                add(a.waves, flick(480), Brush.horizontalGradient(0.499f to Color.Transparent, 0.501f to Color.White, startX = 0f, endX = 1024f))
            }
            add(a.beam, flick(650) * hum)
        }
        // първо логото потъва във фона, а сиянието му се разлива по екрана
        if (melt > 0f) back(1f, cover = melt)
        logo { glow(MIDDLE, mix(620f, 1500f, leave), (0.10f * flick(370) + 0.24f * flick(650) + 0.10f * bump(1080, 1900)) * (1f - leave), hot = false) }
        // после фонът бавно открива приложението
        vanish(k(1850, 2750, Soft))
    }

    /** Логото се сглобява: плочката каца, вълните долитат отстрани, лъчът се качва на степени. После отлита към заглавието. */
    fun build() {
        val out = k(1360, 1850, InOut)
        back(k(0, 260))
        // фонът си отива пръв, а плочката остава, докато стигне до името „Лъч“ горе вляво
        vanish(k(1400, 1700))
        val home = with(d) { Offset(48.dp.toPx(), top + 36.dp.toPx()) } // заглавието „Лъч“ на началния екран
        val land = mix(1.45f, 1f, k(0, 430, OutBack)); val zoom = mix(1f, 0.13f, out)
        val body: DrawScope.() -> Unit = {
            withTransform({ scale(land, land, MIDDLE) }) { tile(k(0, 260)) }
            val hop = -26f * bump(300, 520) + 7f * bump(520, 640)
            art?.let { a ->
                ring(hop)
                val bands = arrayOf(150f to 236f, 236f to 307f, 307f to 480f)
                if (t >= 940) add(a.waves, 1f) else for ((i, b) in bands.withIndex()) {
                    val p = k(430 + i * 90, 760 + i * 90, OutBack); val g = k(430 + i * 90, 560 + i * 90); if (g <= 0f) continue
                    val e = b.second; val mask = Brush.radialGradient(0f to Color.Transparent, (b.first - 1f) / e to Color.Transparent, b.first / e to Color.White, 0.998f to Color.White, 1f to Color.Transparent, center = WAVES, radius = e)
                    for (side in intArrayOf(-1, 1)) clip(side) { add(a.waves, g, mask, Offset(side * 260f * (1f - p), 0f)) }
                }
                var r = 0f; for (i in 0..3) r += floatArrayOf(60f, 250f, 190f, 330f)[i] * k(820 + i * 85, 930 + i * 85, Out)
                if (t >= 1185) add(a.beam, 1f) else if (r > 0f) add(a.beam, 1f, within(LENS, r, 40f))
                glow(LENS, 240f, 0.8f * bump(800, 1100))
                add(a.edge, (k(1120, 1200) + 1.1f * bump(1120, 1400)) * (1f - out)); add(a.beam, 0.5f * bump(1120, 1400)); add(a.waves, 0.5f * bump(1120, 1400))
            } ?: ring()
        }
        if (out <= 0f) logo(zoom, body = body)
        else logo(zoom, move = (home - mid) * out) {
            // при отлитането се вижда само плочката, без сиянието около нея
            clipPath(Path().apply { addRoundRect(RoundRect(Rect(90f, 90f, 934f, 934f), CornerRadius(200f))) }) { body() }
        }
        // накрая плочката се стопява в заглавието
        val melt = k(1690, 1850); if (melt > 0f) vanish(melt)
    }

    private inline fun DrawScope.clip(side: Int, body: DrawScope.() -> Unit) = withTransform({ if (side < 0) clipRect(-2000f, -2000f, WAVES.x, 3000f) else clipRect(WAVES.x, -2000f, 3000f, 3000f) }) { body() }

    /** Логото светва и камерата се гмурка в лещата; отвъд нея е приложението. */
    fun dive() {
        back(k(0, 260))
        val go = k(720, 1240, In)
        val zoom = mix(mix(1f, 1.07f, k(0, 720, InOut)), 11f, go)
        logo(zoom, LENS, (mid - at(LENS)) * k(700, 1200, InOut)) {
            tile(k(20, 320, Out)); ring()
            val a = art ?: return@logo
            val g = k(120, 480, InOut); val more = 0.7f * bump(420, 1000)
            add(a.beam, g + more); add(a.waves, g + more); add(a.edge, g + more)
            glow(LENS, mix(90f, 260f, k(420, 1000)), k(300, 800))
        }
        with(d) {
            val c = at(LENS) + (mid - at(LENS)) * k(700, 1200, InOut); val f = k(980, 1240, In); val r = hypot(size.width, size.height) * (0.15f + 0.9f * f)
            if (f > 0f) drawCircle(Brush.radialGradient(0f to Color(0xFFFFB27A), 0.35f to Color(0xFFFF6B4A), 0.8f to Color(0xFFD9382E).copy(alpha = 0.9f), 1f to Color(0xFFD9382E).copy(alpha = f * f), center = c, radius = r), r, c, alpha = f)
        }
        vanish(k(1230, 1500, InOut))
    }
}
