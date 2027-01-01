package bg.lach.remote

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import bg.lach.core.*
import bg.lach.remote.ui.LachRoot
import bg.lach.remote.ui.arrival
import bg.lach.remote.ui.loadLogo
import bg.lach.remote.ui.millis
import bg.lach.remote.ui.openingFrame
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files
import java.time.Duration

/** Предавател за тестовете: помни изпратеното и „чува“ зададен сигнал. */
class FakeBlaster : IrBlaster {
    override val state = MutableStateFlow<BlasterState>(BlasterState.Ready("Ocrustar EKX5S-T", "045C:0184", "02AA"))
    val sent = ArrayList<IrSignal>()
    val hears = ArrayDeque<IntArray>()
    override fun connect(again: Boolean) = Unit
    override suspend fun send(signal: IrSignal) { sent += signal }
    override suspend fun learn(timeoutMs: Long): IntArray? = hears.removeFirstOrNull() ?: awaitCancellation()
}

/** Минава през екраните с истинските бази и записва по една снимка от всеки в docs/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fake = FakeBlaster()
    private val web = FakeWeb()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val dir = Files.createTempDirectory("lach").toFile()
    private lateinit var vm: MainViewModel

    private fun start(lib: Library = Library()) {
        val assets = ui.activity.assets
        val store = Store(File(dir, "library.json"), scope); store.update { lib }
        vm = MainViewModel(fake, store, Databases(scope) { assets.open(it) }, Updater(ui.activity, web))
        runBlocking { vm.data.codes.await(); vm.data.ac.await() }
        ui.setContent { LachRoot(vm) }
    }

    private fun shot(name: String) { ui.waitForIdle(); ui.onRoot().captureRoboImage(File(System.getProperty("shots"), "$name.png").path) }
    private fun await(text: String) = ui.waitUntil(20_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun press(label: String) = ui.onAllNodesWithContentDescription(label).onFirst().performSemanticsAction(SemanticsActions.OnClick)

    private suspend fun remote(c: Category, brand: String, name: String, room: String, vararg need: Key): SavedDevice {
        val db = vm.data.codes.await()
        val r = db.remotes(c, brand).maxBy { r -> need.count { db.has(r, it) } * 100 + r.size.coerceAtMost(60) }
        return r.toDevice(db.buttons(r), name, room)
    }

    private fun demo(theme: ThemeMode = ThemeMode.DARK, accent: Int = 0) = runBlocking {
        val ac = vm.data.ac.await().candidates("Gree").first()
        val tv = remote(Category.TV, "Samsung", "Телевизор", "Хол", Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.CH_UP, Key.CH_DOWN, Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.OK, Key.N1, Key.PLAY, Key.RED).copy(id = "tv", pinned = true)
        val air = SavedDevice("ac", "Климатик", Category.AC, "Gree", room = "Спалня", acTable = ac.id, acState = ac.fit(AcState(true, AcMode.COOL, 23)))
        val audio = remote(Category.AUDIO, "Yamaha", "Уредба", "Хол", Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.MUTE).copy(id = "audio")
        val db = vm.data.codes.await(); val l = db.brands(Category.LED).flatMap { db.remotes(Category.LED, it.name) }.maxBy { r -> listOf(Key.RED, Key.GREEN, Key.BLUE, Key.WHITE, Key.BRIGHT_UP, Key.BRIGHT_DOWN).count { db.has(r, it) } * 100 - r.size }
        val led = l.toDevice(db.buttons(l), "LED лента", "Детска").copy(id = "led")
        val fan = remote(Category.FAN, db.brands(Category.FAN).first().name, "Вентилатор", "Спалня", Key.POWER, Key.SPEED).copy(id = "fan")
        val movie = Scene("m", "Филмова вечер", "movie", listOf(SceneStep("tv", tv.powerButton!!.id), SceneStep("audio", audio.powerButton!!.id), SceneStep("ac", ac = air.acState)))
        vm.update { Library(devices = listOf(tv, air, audio, led, fan), scenes = listOf(movie, Scene("n", "Лека нощ", "night", movie.steps)), settings = Settings(theme = theme, accent = accent, welcomeSeen = true)) }
    }

    @Test fun home() {
        start(); shot("01-nachalo-prazno")
        demo(); await("Уредба"); shot("02-nachalo")
        vm.settings { it.copy(theme = ThemeMode.LIGHT, accent = 1) }; shot("03-nachalo-svetlo")
        vm.settings { it.copy(theme = ThemeMode.DARK, accent = 0) }
        press("Вкл/Изкл Телевизор"); ui.waitUntil(5_000) { fake.sent.size == 1 }
        press("Звук +"); ui.waitUntil(5_000) { fake.sent.size == 2 }
        vm.settings { it.copy(welcomeSeen = false) }; vm.held(up = false); ui.mainClock.autoAdvance = false; vm.tap(vm.library.value.device("tv")!!.powerButton!!.code); ui.mainClock.advanceTimeBy(120)
        ui.onRoot().captureRoboImage(File(System.getProperty("shots"), "23-lych.png").path); ui.mainClock.autoAdvance = true
    }

    @Test fun remotes() {
        start(); demo()
        for ((id, name) in listOf("tv" to "04-televizor", "ac" to "05-klimatik", "audio" to "06-uredba", "led" to "07-led", "fan" to "08-ventilator")) { vm.home(Screen.Remote(id)); ui.waitForIdle(); if (id == "ac") await("Вентилатор"); shot(name) }
        vm.home(Screen.Remote("tv")); ui.waitForIdle(); ui.onNodeWithText("Цифри").performClick(); shot("09-cifri")
        val n = fake.sent.size; press("1"); ui.waitUntil(5_000) { fake.sent.size == n + 1 }
        vm.settings { it.copy(theme = ThemeMode.LIGHT, accent = 3) }; vm.home(Screen.Remote("ac")); await("Вентилатор"); shot("10-klimatik-svetlo")
        // три бързи натискания: един сигнал, с крайната температура
        repeat(3) { press("По-топло"); ui.waitForIdle() }
        val d = vm.library.value.device("ac")!!; assertEquals(26, d.acState.temp)
        assertEquals("още чака", n + 1, fake.sent.size)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); ui.waitUntil(5_000) { fake.sent.size == n + 2 }
        val t = runBlocking { vm.table(d)!! }
        assertArrayEquals(t.state(d.acState)!!.timings, fake.sent.last().timings)
    }

    @Test fun adding() {
        start(); demo()
        vm.home(Screen.AddDevice); shot("11-dobavi")
        vm.home(Screen.Method(Category.TV)); shot("12-nachini")
        vm.home(Screen.Brands(Category.TV, true)); await("варианта"); shot("13-marki")
        vm.home(Screen.Scan(Category.TV, "Samsung")); await("Пробвай код 1"); ui.onNodeWithText("Пробвай код 1").performClick(); await("Да, реагира"); shot("14-tyrsene")
        ui.onNodeWithText("Да, реагира").performClick(); await("Работи, запази го"); shot("15-proba")
        ui.onNodeWithText("Работи, запази го").performClick(); await("Как да се казва?"); ui.onNodeWithText("Запази").performClick(); ui.waitForIdle()
        assertEquals(6, vm.library.value.devices.size)
    }

    @Test fun identify() {
        start(); demo()
        vm.home(Screen.Identify(null)); ui.waitForIdle(); ui.mainClock.autoAdvance = false; ui.mainClock.advanceTimeBy(700)
        ui.onRoot().captureRoboImage(File(System.getProperty("shots"), "16-slusha.png").path); ui.mainClock.autoAdvance = true
        vm.home()
        fake.hears += vm.library.value.device("tv")!!.powerButton!!.code.press().timings
        vm.open(Screen.Identify(Category.TV)); await("Samsung"); shot("17-pozna")
        val t = runBlocking { vm.data.ac.await().candidates("Daikin").first() }
        fake.hears += t.state(t.fit(AcState(true, AcMode.HEAT, 22)))!!.timings
        vm.home(Screen.Identify(Category.AC)); await("климатик"); shot("18-pozna-klimatik"); await("отопление, 22°")
    }

    @Test fun rest() {
        start(); demo()
        vm.home(Screen.Settings); shot("19-nastroiki")
        vm.home(Screen.SceneEdit("m")); shot("20-scena")
        vm.home(Screen.Edit("tv")); shot("21-redakcia")
    }

    /** Учене на бутон от старото дистанционно и пускане на сцена. */
    @Test fun learnAndScene() {
        start(); demo()
        val code = IrCode.Parsed(Proto.NEC, 0x12, 0x34); fake.hears += code.press().timings
        vm.home(Screen.Edit("fan")); ui.waitForIdle(); ui.onNodeWithText("Научи бутон").performClick(); await("Чух го"); shot("24-uchene")
        ui.onNodeWithText("Какъв е този бутон?").performTextInput("Йонизатор"); ui.onNodeWithText("Запази").performScrollTo().performClick(); ui.waitForIdle()
        val b = vm.library.value.device("fan")!!.buttons.last(); assertEquals("Йонизатор", b.label); assertEquals(code, b.code)
        vm.home(); ui.waitForIdle(); vm.runScene(vm.library.value.scenes.first { it.id == "m" })
        repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); ui.waitForIdle() }
        assertEquals(3, fake.sent.size); assertNull(vm.runningScene)
    }

    /** Изписванията в базата са всякакви; надписите трябва да са на български. */
    @Test fun names() {
        start()
        for ((n, k) in listOf("VOL_DWN" to Key.VOL_DOWN, "Brightness_dn" to Key.BRIGHT_DOWN, "VOLUME_PLUS" to Key.VOL_UP, "ChnDn" to Key.CH_DOWN, "STOP (raw)" to Key.STOP, "Rigth" to Key.RIGHT, "Enter_ok" to Key.OK, "KEY_VOLUMEUP" to Key.VOL_UP, "Dn" to Key.DOWN, "SLOW" to null, "Banana" to null)) assertEquals(n, k, Key.of(n))
        for ((n, t) in listOf("INPUT_3" to "Вход 3", "NIGHT_MODE" to "Нощен режим", "Tuning -" to "Настройка −", "SLOW" to "Бавно", "FOO_BAR" to "Foo bar")) assertEquals(t, prettyName(n))
        val db = runBlocking { vm.data.codes.await() }; val r = db.remotes(Category.TV, "Samsung").first { it.model.startsWith("BN59-01179A") }; val d = r.toDevice(db.buttons(r), "ТВ")
        for (k in listOf(Key.VOL_UP, Key.VOL_DOWN, Key.CH_UP, Key.CH_DOWN) + Key.COLORS) assertNotNull("$k", d.button(k))
        val all = db.remotes.sumOf { x -> db.buttons(x).size }; val bg = db.remotes.sumOf { x -> db.buttons(x).count { b -> val l = b.key?.bg ?: prettyName(b.name); l.any { it in 'А'..'я' } || l.none { it in 'A'..'z' } || b.key != null } }
        println("ПРЕВЕДЕНИ НАДПИСИ: ${bg * 100 / all}%")
    }

    /** Предавателят сочи към уреда: екранът се обръща, а страничните бутони остават логични. */
    @Test fun flipped() {
        start(); demo(); vm.home(Screen.Remote("tv")); ui.waitForIdle()
        vm.held(up = true); assertTrue(vm.flipped)
        ui.waitForIdle(); ui.mainClock.advanceTimeBy(1_200); shot("22-obyrnat")
        val tv = vm.library.value.device("tv")!!
        assertTrue(vm.volume(up = true, repeat = false)); ui.waitUntil(5_000) { fake.sent.size == 1 }
        assertArrayEquals(tv.button(Key.VOL_DOWN)!!.code.press(true).timings, fake.sent[0].timings)
        vm.flip(); assertFalse("ръчното обръщане печели", vm.flipped)
        vm.held(up = true); assertFalse("без ново завъртане сензорът не го отменя", vm.flipped)
        vm.held(up = false); vm.held(up = true); assertTrue(vm.flipped)
        vm.hold(HoldMode.NORMAL); vm.held(up = false); vm.held(up = true); assertFalse(vm.flipped)
    }

    /** Прозорецът за нова версия: отваря се сам, тегли, обяснява грешката, а след „По-късно“ остава само ред на началния екран. */
    @Test fun updates() {
        web.publish(99, "1.4", ByteArray(5_400_000), news = "\"Нови марки климатици\",\"По-бързо разпознаване на старо дистанционно\"", sha = "0".repeat(64))
        start(); vm.startUpdates(); await("Нова версия 1.4"); await("Първия път Android ще поиска"); await("Обнови"); demo(); await("Уредба"); shot("28-nova-versiya")
        ui.onNodeWithText("Обнови").performClick(); await("пристигна повреден"); await("Опитай пак")
        ui.onNodeWithText("По-късно").performClick(); ui.waitUntil(5_000) { !vm.updater.ask.value }; ui.waitForIdle(); ui.onNodeWithText("По-късно").assertDoesNotExist(); await("Нова версия 1.4"); shot("27-nova-versiya-red")
        ui.onNodeWithText("Нова версия 1.4").performClick(); await("По-късно"); ui.onNodeWithText("По-късно").performClick(); ui.waitUntil(5_000) { !vm.updater.ask.value }
        // отворено дистанционно не се прекъсва; прозорецът изчаква връщането
        vm.home(Screen.Remote("tv")); vm.updater.open(); ui.waitForIdle(); ui.onNodeWithText("По-късно").assertDoesNotExist(); vm.home(); await("По-късно"); vm.updater.later(); ui.waitForIdle()
        vm.home(Screen.Settings); await("Как държиш"); fun to(t: String) = ui.onNode(hasScrollAction()).performScrollToNode(hasText(t, substring = true))
        to("Провери сега"); ui.onNodeWithText("Провери сега").performClick(); await("По-късно"); ui.onNodeWithText("По-късно").performClick(); ui.waitUntil(5_000) { !vm.updater.ask.value }; ui.waitForIdle(); to("Данните ти остават"); shot("29-obnovyavane")
        web.publish(1, "1.0", ByteArray(5)); ui.onNodeWithText("Провери сега").performClick(); await("Имаш последната версия")
        web.files.clear(); ui.onNodeWithText("Провери сега").performClick(); await("Няма връзка с GitHub")
        ui.onNodeWithText("Проверявай за нова версия").performClick(); assertFalse(vm.library.value.settings.updates)
        vm.settings { it.copy(theme = ThemeMode.LIGHT) }; web.publish(99, "1.4", ByteArray(5_400_000), news = "\"Нови марки климатици\""); ui.onNodeWithText("Провери сега").performClick(); ui.waitUntil(5_000) { vm.updater.state.value is Update.Found }; shadowOf(ui.activity.packageManager).setCanRequestPackageInstalls(true); vm.home(); await("Обнови"); ui.onNodeWithText("Първия път", substring = true).assertDoesNotExist(); shot("30-nova-versiya-svetlo")
    }

    /** Всяка анимация тръгва, свършва сама и отдолу остава приложението. */
    @Test fun openings() {
        start(); demo(); await("Уредба"); ui.mainClock.autoAdvance = false; val art = loadLogo(ui.activity.resources)
        assertTrue(art.tile.width == 1024)
        /** Пуска анимацията и връща колко е траяла по часовника на екрана. */
        fun run(o: OpenStyle): Long {
            ui.runOnUiThread { vm.play(o) }; ui.waitForIdle(); ui.mainClock.advanceTimeByFrame(); ui.waitForIdle()
            val from = ui.mainClock.currentTime; while (vm.opening != null && ui.mainClock.currentTime - from < 4_000) { ui.mainClock.advanceTimeBy(100); ui.waitForIdle() }
            assertNull("$o не свърши", vm.opening); return (ui.mainClock.currentTime - from).also { println("$o: $it ms") }
        }
        for (o in OpenStyle.PLAYABLE) { val ms = run(o); assertTrue("$o: $ms", ms in o.millis..o.millis + 300 && ms <= 3_050); press("Звук +"); ui.mainClock.advanceTimeBy(200); ui.waitForIdle() }
        ui.waitUntil(5_000) { fake.sent.size == 5 }
        ui.runOnUiThread { vm.play(OpenStyle.NONE) }; assertNull(vm.opening)
        ui.runOnUiThread { vm.play(OpenStyle.RANDOM) }; assertTrue(vm.opening in OpenStyle.PLAYABLE); ui.runOnUiThread { vm.opened() }; ui.mainClock.advanceTimeByFrame()
        // докосване я прескача и не натиска нищо от екрана отдолу
        ui.runOnUiThread { vm.play(OpenStyle.BUILD) }; ui.waitForIdle(); ui.mainClock.advanceTimeBy(64); ui.waitForIdle()
        ui.onRoot().performTouchInput { down(center); up() }; repeat(3) { ui.waitForIdle(); ui.mainClock.advanceTimeBy(100) }; ui.waitForIdle(); assertNull(vm.opening); ui.mainClock.autoAdvance = true
        assertEquals(5, fake.sent.size); assertEquals(1, vm.stack.size)
        vm.home(Screen.Settings); await("Как държиш"); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Анимация при отваряне")); ui.mainClock.autoAdvance = false; ui.onNodeWithText("Сонар").performClick(); ui.waitForIdle()
        assertEquals(OpenStyle.SONAR, vm.opening); ui.runOnUiThread { vm.opened() }; assertEquals(OpenStyle.SONAR, vm.library.value.settings.opening); ui.mainClock.autoAdvance = true
        shot("25-animacii"); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Версия", substring = true)); shot("26-za-lych")
    }

    /**
     * Снима истинското приложение, докато се отваря. С -Pframes=папка записва всеки кадър (по 16 ms), с -Ponly=NEON само един вариант.
     * Без тях прави по три снимки за docs/screens/otvariane.
     */
    @Test @Config(application = android.app.Application::class, qualifiers = "w411dp-h891dp-280dpi") fun openingFrames() {
        val all = System.getProperty("frames").orEmpty(); val only = System.getProperty("only").orEmpty()
        start(); demo(); await("Уредба"); loadLogo(ui.activity.resources)
        for (o in OpenStyle.PLAYABLE) {
            if (only.isNotEmpty() && o.name != only) continue
            vm.settings { it.copy(theme = if (all.isEmpty() && o.ordinal % 2 == 1) ThemeMode.LIGHT else ThemeMode.DARK) }; ui.waitForIdle()
            ui.mainClock.autoAdvance = false; ui.runOnUiThread { vm.play(o) }; ui.waitForIdle()
            val stills = listOf(0.28f, 0.55f, 0.88f).map { (it * o.millis / 16).toInt() + 3 }; var i = 0 // първите два-три кадъра чакат екрана отдолу
            while (vm.opening != null) {
                assertTrue("$o не свършва", i < 300); ui.mainClock.advanceTimeByFrame(); ui.waitForIdle()
                val f = if (all.isNotEmpty()) File(all, "${o.name.lowercase()}/%03d.png".format(i)) else if (i in stills) File(System.getProperty("shots"), "otvariane/${o.name.lowercase()}-${stills.indexOf(i) + 1}.png") else null
                f?.let { it.parentFile!!.mkdirs(); ui.onRoot().captureRoboImage(it.path) }; i++
            }
            ui.mainClock.autoAdvance = true; ui.waitForIdle()
        }
    }
}
