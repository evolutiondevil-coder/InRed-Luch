package bg.lach.remote

import android.content.pm.ActivityInfo
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Истинското приложение, но без да излиза в интернет по време на тест. */
class QuietApp : LachApp() { val web = FakeWeb(); override val updater by lazy { Updater(this, web) } }

/** Истинското стартиране: LachApp, MainActivity, USB слоят и посоката на екрана. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = QuietApp::class, qualifiers = "w411dp-h891dp-420dpi")
class LaunchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun startsAndTurns() {
        val vm = ViewModelProvider(ui.activity)[MainViewModel::class.java]
        // анимацията тръгва сама при първото отваряне, свършва и не се повтаря
        assertTrue("анимацията трябва да е тръгнала", vm.library.value.settings.opening == bg.lach.core.OpenStyle.NEON && vm.greeted)
        ui.waitUntil(30_000) { vm.opening == null }
        ui.runOnUiThread { vm.greet() }; assertNull(vm.opening)
        ui.waitUntil(5_000) { (ui.activity.application as QuietApp).web.asked == listOf(bg.lach.core.Release.LATEST) } // и веднъж пита за нова версия
        ui.onNodeWithText("Едно дистанционно за всичко вкъщи").assertExists()
        ui.onNodeWithText("Включи предавателя в USB порта").assertExists()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
        ui.runOnUiThread { vm.held(up = true) }; ui.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ui.activity.requestedOrientation)
        ui.runOnUiThread { vm.flip() }; ui.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
        // без отворено дистанционно страничните бутони си остават на телефона
        assertFalse(vm.volume(up = true, repeat = false))
        ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)) }
        ui.onNodeWithText("Избери уред от списък").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Какъв е уредът?").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle()
        ui.onNodeWithText("Едно дистанционно за всичко вкъщи").assertExists()
    }
}
