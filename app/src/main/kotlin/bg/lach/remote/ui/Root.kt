package bg.lach.remote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import bg.lach.remote.MainViewModel
import bg.lach.remote.Screen
import kotlinx.coroutines.flow.collectLatest

@Composable
fun LachRoot(vm: MainViewModel) {
    val lib by vm.library.collectAsState()
    val style = vm.opening; val clock = remember(style) { Animatable(0f) }
    val dark by remember(style) { derivedStateOf { style?.dark(clock.value) ?: false } }
    LachTheme(lib.settings.theme, lib.settings.accent, darkBars = dark) {
        CompositionLocalProvider(LocalHaptics provides lib.settings.haptics, LocalHold provides lib.settings.repeatHold) {
            BackHandler(vm.stack.size > 1) { vm.back() }
            val snack = remember { SnackbarHostState() }
            LaunchedEffect(Unit) { vm.messages.collectLatest { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(it, duration = SnackbarDuration.Short) } }
            Turned(vm.flipped) {
                // Фонът стига до ръба, а екраните свършват над долната лента и клавиатурата: под тях никога няма нищо скрито.
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).graphicsLayer { val p = style?.arrival(clock.value) ?: 1f; scaleX = 0.94f + 0.06f * p; scaleY = scaleX }.bottomSafe().imePadding()) { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    var depth by remember { mutableIntStateOf(1) }
                    AnimatedContent(vm.stack.last(), transitionSpec = {
                        val dir = if (vm.stack.size >= depth) 1 else -1
                        depth = vm.stack.size
                        (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { dir * it / 12 }) togetherWith fadeOut(tween(100))
                    }, label = "screen") { Show(it, vm) }
                    // списъкът избледнява към долната лента, вместо да се отрязва рязко
                    val bg = MaterialTheme.colorScheme.background
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg))))
                } }
                BeamGlow(vm.beam, fromTop = vm.flipped)
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).bottomSafe().padding(bottom = 72.dp))
                style?.let { Opening(it, clock) { vm.opened() } }
                // Новата версия се показва сама, но след анимацията и без да прекъсва работата с някое дистанционно.
                val ask by vm.updater.ask.collectAsState(); val at = vm.stack.last()
                if (ask && style == null && (at == Screen.Home || at == Screen.Settings)) UpdateSheet(vm)
            }
        }
    }
}

@Composable
private fun Show(s: Screen, vm: MainViewModel) = when (s) {
    Screen.Home -> HomeScreen(vm)
    Screen.AddDevice -> AddDeviceScreen(vm)
    is Screen.Method -> MethodScreen(vm, s.category)
    is Screen.Brands -> BrandsScreen(vm, s.category, s.scan)
    is Screen.Models -> ModelsScreen(vm, s.category, s.brand)
    is Screen.Scan -> ScanScreen(vm, s.category, s.brand)
    is Screen.AcScan -> AcScanScreen(vm, s.brand)
    is Screen.Identify -> IdentifyScreen(vm, s.category)
    is Screen.Preview -> PreviewScreen(vm, s.remotes)
    is Screen.AcPreview -> AcPreviewScreen(vm, s.tables, s.state)
    is Screen.Remote -> RemoteScreen(vm, s.deviceId)
    is Screen.Edit -> EditScreen(vm, s.deviceId)
    is Screen.SceneEdit -> SceneScreen(vm, s.sceneId)
    Screen.Settings -> SettingsScreen(vm)
}
