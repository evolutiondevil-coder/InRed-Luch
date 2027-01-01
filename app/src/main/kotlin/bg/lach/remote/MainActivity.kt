package bg.lach.remote

import android.animation.ValueAnimator
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.OrientationEventListener
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import bg.lach.remote.ui.LachRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels {
        val app = application as LachApp
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(app.blaster, app.store, app.data, app.updater) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vm = vm // създава се тук, а не вътре в snapshotFlow, където състоянието е само за четене
        // Телефон с изключени анимации (Достъпност) отваря приложението направо.
        if (ValueAnimator.areAnimatorsEnabled()) vm.greet()
        // Началният екран на Android 12+ е същият пръстен като в първия кадър, затова се маха веднага, без свой преход.
        if (Build.VERSION.SDK_INT >= 31 && vm.opening != null) splashScreen.setOnExitAnimationListener { it.remove() }
        window.setBackgroundDrawableResource(R.color.window)
        // Мястото под системните ленти се оцветява от приложението; Android не бива да слага свой полупрозрачен слой отгоре.
        val clear = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent { LachRoot(vm) }
        // Повечето телефони не се обръщат сами на 180°, затова посоката се следи тук и се иска изрично.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { vm.flipped }.collect { requestedOrientation = if (it) ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            }
        }
    }

    private val tilt by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) = when (degrees) {
                in 125..235 -> vm.held(up = true)
                in 0..55, in 305..359 -> vm.held(up = false)
                else -> Unit // настрани или легнал върху маса: остава, както е било
            }
        }
    }

    override fun onStart() { super.onStart(); tilt.enable(); vm.startUpdates() }
    override fun onStop() { tilt.disable(); super.onStop() }

    override fun onResume() {
        super.onResume()
        vm.blaster.connect(again = false)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val up = when (event.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> true; KeyEvent.KEYCODE_VOLUME_DOWN -> false; else -> return super.dispatchKeyEvent(event) }
        if (event.action == KeyEvent.ACTION_DOWN && vm.volume(up, event.repeatCount > 0)) return true
        if (event.action == KeyEvent.ACTION_UP && vm.volumeTarget != null && vm.library.value.settings.volumeKeys) return true
        return super.dispatchKeyEvent(event)
    }
}
