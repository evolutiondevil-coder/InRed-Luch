package bg.lach.remote.ui

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay

/** Отстъпи, които пазят и от камерата: при обърнат телефон изрезът ѝ е в долния край. */
fun Modifier.bottomSafe(): Modifier = composed { windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)) }
fun Modifier.topSafe(): Modifier = composed { windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)) }

/** При всяко излъчване от ръба с USB порта проблясва лъч: показва откъде излиза сигналът. */
@Composable
fun BeamGlow(shots: Int, fromTop: Boolean) {
    val a = LocalLook.current.accent; val t = remember { Animatable(0f) }
    LaunchedEffect(shots) { if (shots > 0) { t.snapTo(1f); t.animateTo(0f, tween(650, easing = LinearOutSlowInEasing)) } }
    Canvas(Modifier.fillMaxSize()) {
        val g = t.value; if (g <= 0.01f) return@Canvas
        val y = if (fromTop) 0f else size.height; val r = size.width * (0.45f + 0.45f * (1f - g))
        drawCircle(Brush.radialGradient(listOf(a.b.copy(alpha = 0.60f * g), a.a.copy(alpha = 0.28f * g), Color.Transparent), Offset(size.width / 2, y), r), r, Offset(size.width / 2, y))
    }
}

/** Рисунка: телефонът е с USB порта напред и предавателят сочи към уреда. */
@Composable
fun AimPicture(modifier: Modifier = Modifier) {
    val a = LocalLook.current.accent; val c = MaterialTheme.colorScheme; val beam = LocalLook.current.beam
    val p by rememberInfiniteTransition(label = "aim").animateFloat(0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
    Canvas(modifier.aspectRatio(100f / 114f)) {
        val u = size.width / 100f
        fun o(x: Float, y: Float) = Offset(x * u, y * u)
        fun s(w: Float, h: Float) = Size(w * u, h * u)
        // телевизор
        drawRoundRect(c.surfaceContainerHighest, o(24f, 2f), s(52f, 27f), CornerRadius(4 * u)); drawRoundRect(a.a.copy(alpha = 0.20f + 0.35f * p), o(27f, 5f), s(46f, 21f), CornerRadius(2.4f * u)); drawRoundRect(c.surfaceContainerHighest, o(42f, 31f), s(16f, 2.4f), CornerRadius(1.2f * u))
        // лъч
        val cone = Path().apply { moveTo(48f * u, 53f * u); lineTo(29f * u, 34f * u); lineTo(71f * u, 34f * u); lineTo(52f * u, 53f * u); close() }
        drawPath(cone, Brush.verticalGradient(listOf(a.b.copy(alpha = 0f), a.a.copy(alpha = 0.75f * p)), 34f * u, 53f * u))
        // предавател и телефон
        drawRoundRect(beam, o(45.5f, 51f), s(9f, 9f), CornerRadius(2.6f * u)); drawRect(c.onSurfaceVariant, o(48f, 60f), s(4f, 3f))
        drawRoundRect(c.surfaceContainerHighest, o(33f, 63f), s(34f, 50f), CornerRadius(6 * u)); drawRoundRect(c.background, o(35f, 65f), s(30f, 48f), CornerRadius(4.4f * u))
        drawCircle(c.surfaceContainerHighest, 6.2f * u, o(50f, 80f)); drawCircle(beam, 2.6f * u, o(50f, 80f))
    }
}

/**
 * Обикновено самият Android обръща екрана. Ако телефонът откаже, съдържанието се завърта тук.
 * Докато се пише, остава право, защото клавиатурата не може да се обърне.
 */
@Composable
fun Turned(flipped: Boolean, content: @Composable BoxScope.() -> Unit) {
    val view = LocalView.current
    var refused by remember { mutableStateOf(false) }
    val want by rememberUpdatedState(flipped)
    LaunchedEffect(flipped) { if (flipped) { delay(900); refused = view.display?.rotation == Surface.ROTATION_0 } else refused = false }
    DisposableEffect(view) {
        val dm = view.context.getSystemService(DisplayManager::class.java)
        val l = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) { if (view.display?.rotation != Surface.ROTATION_0 || !want) refused = false }
        }
        dm.registerDisplayListener(l, Handler(Looper.getMainLooper()))
        onDispose { dm.unregisterDisplayListener(l) }
    }
    val turn = refused && flipped && !WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(if (turn) Modifier.safeDrawingPadding().rotate(180f) else Modifier), content = content)
}
